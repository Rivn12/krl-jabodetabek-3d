package id.krlsim.bogor3d

import id.krlsim.bogor3d.model.AppScreen
import id.krlsim.bogor3d.model.RailCondition
import id.krlsim.bogor3d.model.Reverser
import id.krlsim.bogor3d.model.TrainCatalog
import id.krlsim.bogor3d.model.TripConfig
import id.krlsim.bogor3d.model.WeatherType
import id.krlsim.bogor3d.simulation.BogorLineRoute
import id.krlsim.bogor3d.simulation.TrackSpline
import id.krlsim.bogor3d.simulation.TrainSimulation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class TrainSimulationTest {

    @Test
    fun bogorLineHas24OrderedStationsAndRealisticElevation() {
        val stations = BogorLineRoute.stations
        assertEquals(24, stations.size)
        assertEquals("B01", stations.first().code)
        assertEquals("Jakarta Kota", stations.first().name)
        assertEquals("B26", stations.last().code)
        assertEquals("Bogor", stations.last().name)

        for (i in 1 until stations.size) {
            assertTrue(
                "Stations must have strictly increasing distances",
                stations[i].distanceMeters > stations[i - 1].distanceMeters
            )
        }
        assertTrue(stations.last().elevationMeters > 200f)
        // Jakarta Kota is ground-level; elevated viaduct spans Jayakarta through Manggarai L2; Depok is ground-level
        assertFalse(BogorLineRoute.isElevatedAt(0f))
        assertTrue(BogorLineRoute.isElevatedAt(stations[1].distanceMeters))  // B02 Jayakarta
        assertTrue(BogorLineRoute.isElevatedAt(stations[7].distanceMeters))  // B09 Manggarai L2
        assertFalse(BogorLineRoute.isElevatedAt(stations[19].distanceMeters)) // B21 Depok
    }

    @Test
    fun timetableSupportsBothDirections() {
        val south = BogorLineRoute.buildSchedule(0, 23, 60_780f)
        assertEquals(24, south.size)
        assertEquals("B01", south.first().station.code)
        assertEquals("B26", south.last().station.code)
        for (i in 1 until south.size) {
            assertTrue(south[i].arrivalTimeSec > south[i - 1].departureTimeSec)
        }

        val north = BogorLineRoute.buildSchedule(23, 0, 26_100f)
        assertEquals(24, north.size)
        assertEquals("B26", north.first().station.code)
        assertEquals("B01", north.last().station.code)
        assertEquals("16:53:00", BogorLineRoute.formatClock(60_780f))
    }

    @Test
    fun trackSplineFollowsRealGpsGeographyAndUphillGradeNearBogor() {
        val pKota = TrackSpline.sample(0f)
        val pManggarai = TrackSpline.sample(BogorLineRoute.stations[7].distanceMeters)
        val pBogor = TrackSpline.sample(BogorLineRoute.TOTAL_LENGTH_METERS)
        val pClimb = TrackSpline.sample(BogorLineRoute.TOTAL_LENGTH_METERS - 3_500f)

        val fwdLen = sqrt(pKota.fwdX * pKota.fwdX + pKota.fwdY * pKota.fwdY + pKota.fwdZ * pKota.fwdZ)
        assertEquals(1.0f, fwdLen, 0.005f)

        // True North-Up GPS check: Manggarai is East (+X) and South (+Z) of Jakarta Kota; Bogor is ~50 km South (+Z)
        assertTrue("Manggarai should lie East of Jakarta Kota", pManggarai.x > pKota.x + 3_000f)
        assertTrue("Manggarai should lie South of Jakarta Kota", pManggarai.z > pKota.z + 7_000f)
        assertTrue("Bogor should lie ~50 km South of Jakarta Kota", pBogor.z > pKota.z + 48_000f)

        assertTrue("Bogor approach should climb uphill", pClimb.grade > 0.004f)
        assertTrue(pClimb.y > pKota.y + 150f)

        val mini = TrackSpline.sampleMinimapWindow(10_000f, 1_500f, 100f)
        assertTrue(mini.size >= 25)
    }

    @Test
    fun trainConsistNeverSeparatesAlongEntireLine() {
        val carPitch = TrainCatalog.JR_205.carLengthMeters + 0.44f // 20.44 m center-to-center
        val carCount = TrainCatalog.JR_205.carCount

        // 1. Verify Jakarta Kota terminal bay tracks (s <= 0) are straight & level for the entire 8-car consist
        val pBuffer = TrackSpline.sample(-168f)
        val pStop = TrackSpline.sample(0f)
        assertEquals(4.0f, pBuffer.y, 0.01f)
        assertEquals(4.0f, pStop.y, 0.01f)
        assertEquals(0f, pBuffer.grade, 0.001f)

        // 2. Sweep the entire 54+ km corridor every 250 m and verify EVERY adjacent car pair stays coupled!
        var headS = 0f
        var maxObservedDist = 0f
        var minObservedDist = Float.MAX_VALUE
        while (headS <= BogorLineRoute.TOTAL_LENGTH_METERS) {
            for (c in 0 until carCount - 1) {
                val sA = headS - 10.0f - c * carPitch
                val sB = headS - 10.0f - (c + 1) * carPitch
                val a = TrackSpline.sample(sA)
                val b = TrackSpline.sample(sB)
                val dx = a.x - b.x
                val dy = a.y - b.y
                val dz = a.z - b.z
                val worldDist = sqrt(dx * dx + dy * dy + dz * dz)
                if (worldDist > maxObservedDist) maxObservedDist = worldDist
                if (worldDist < minObservedDist) minObservedDist = worldDist
                assertTrue(
                    "Cars $c and ${c + 1} separated/compressed at headS=$headS m: worldDist=$worldDist (expected ~20.44m)",
                    worldDist in 20.10f..20.55f
                )
            }
            headS += 250f
        }
        assertTrue("Max inter-car pitch $maxObservedDist must never stretch past 20.55m", maxObservedDist <= 20.55f)
        assertTrue("Min inter-car pitch $minObservedDist must never crush below 20.10m", minObservedDist >= 20.10f)
    }

    @Test
    fun trainAcceleratesBrakesAndHandlesEmergencyLock() {
        val sim = TrainSimulation()
        sim.startTrip(TripConfig(startStationIndex = 0, endStationIndex = 23, startTimeSeconds = 60_780f))

        assertEquals(AppScreen.DRIVING, sim.snapshot().screen)
        assertEquals(0f, sim.snapshot().speedKmh, 0.01f)

        // Apply full power P5 for 12 seconds
        sim.setPowerNotch(5)
        repeat(240) { sim.step(0.05f) }

        val moving = sim.snapshot()
        assertTrue("Train should accelerate above 25 km/h", moving.speedKmh > 25f)
        assertTrue("Train should advance along Bogor line", moving.distanceMeters > 40f)
        assertTrue("Traction lamp should be lit", moving.cabLamps.traksi)

        // Reverser must stay locked while moving
        sim.setReverser(Reverser.REVERSE)
        assertEquals(Reverser.FORWARD, sim.snapshot().reverser)

        // Trigger Emergency Brake and verify train stops cleanly and locks power
        sim.triggerEmergencyBrake()
        assertTrue(sim.snapshot().emergencyLocked)
        assertTrue(sim.snapshot().cabLamps.darurat)
        sim.setPowerNotch(4)
        assertEquals(0, sim.snapshot().powerNotch)

        repeat(400) { sim.step(0.05f) }
        assertEquals(0f, sim.snapshot().speedKmh, 0.1f)

        // Once stopped, Neutral releases Emergency Brake lock
        sim.setNeutral()
        assertFalse(sim.snapshot().emergencyLocked)
        sim.setReverser(Reverser.REVERSE)
        assertEquals(Reverser.REVERSE, sim.snapshot().reverser)
    }

    @Test
    fun saveAndLoadRoundTripRestoresProgress() {
        val sim = TrainSimulation()
        sim.startTrip(
            TripConfig(
                startStationIndex = 0,
                endStationIndex = 23,
                startTimeSeconds = 60_780f,
                trainSpec = TrainCatalog.TM_6000,
                weather = WeatherType.HUJAN,
                railCondition = RailCondition.BASAH,
                trainNumber = "KA 1320"
            )
        )
        sim.setPowerNotch(4)
        repeat(160) { sim.step(0.05f) }
        val before = sim.snapshot()
        val json = sim.exportSaveJson()

        val restoredSim = TrainSimulation()
        assertTrue(restoredSim.importSaveJson(json))
        val after = restoredSim.snapshot()

        assertEquals(AppScreen.DRIVING, after.screen)
        assertEquals(before.distanceMeters, after.distanceMeters, 0.5f)
        assertEquals(before.speedMps, after.speedMps, 0.2f)
        assertEquals(TrainCatalog.TM_6000.id, after.trainSpec.id)
        assertEquals(WeatherType.HUJAN, after.weather)
        assertEquals(RailCondition.BASAH, after.railCondition)
        assertEquals(before.score, after.score)
    }

    @Test
    fun stoppingAtStationOpensDoorsAndSkipDwellAdvancesStop() {
        val sim = TrainSimulation()
        sim.startTrip(TripConfig(startStationIndex = 0, endStationIndex = 2, startTimeSeconds = 60_780f))

        // Drive smoothly from Jakarta Kota (0m) to Jayakarta (1470m) obeying speed limits & starting braking at 310 m
        var guard = 0
        while (sim.snapshot().distanceToNextStopMeters > 310f && guard < 4000) {
            val snap = sim.snapshot()
            val targetKmh = (snap.speedLimitKmh - 4).toFloat()
            if (snap.speedKmh < targetKmh) sim.setPowerNotch(4) else sim.setNeutral()
            sim.step(0.05f)
            guard++
        }
        sim.setNeutral()
        while (sim.snapshot().speedKmh > 0.2f && guard < 8000) {
            val snap = sim.snapshot()
            val d = snap.distanceToNextStopMeters
            val v = snap.speedMps
            if (d <= 2.0f) {
                sim.setBrakeNotch(7)
            } else {
                val neededDecel = (v * v) / (2f * (d - 1.0f))
                val notch = ((neededDecel / 0.85f) * 7f).toInt().coerceIn(0, 7)
                if (notch > 0) sim.setBrakeNotch(notch) else sim.setNeutral()
            }
            sim.step(0.05f)
            guard++
        }
        repeat(10) { sim.step(0.05f) }

        val stopped = sim.snapshot()
        assertTrue(
            "Should stop within +/-8m of Jayakarta, actual error=${stopped.distanceToNextStopMeters}",
            abs(stopped.distanceToNextStopMeters) <= TrainSimulation.STOP_TOLERANCE_METERS
        )
        assertTrue("Doors should open automatically on station stop", stopped.doorsOpen)
        assertTrue("Should record stop evaluation", stopped.stopRecords.isNotEmpty())
        assertEquals("B02", stopped.stopRecords.first().stationCode)

        // Skip dwell time and confirm doors close & next stop becomes B03 Mangga Besar
        sim.skipDwellTime()
        repeat(40) { sim.step(0.05f) }
        assertFalse(sim.snapshot().doorsOpen)
        assertEquals("B03", sim.snapshot().nextScheduledStop?.station?.code)
    }

    @Test
    fun independentLeftRightDoorsAndInterlockWork() {
        val sim = TrainSimulation()
        sim.startTrip(TripConfig(startStationIndex = 0, endStationIndex = 23, startTimeSeconds = 60_780f))

        // Initially closed -> no interlock
        assertFalse(sim.snapshot().doorInterlockActive)
        assertFalse(sim.snapshot().leftDoorsOpen)
        assertFalse(sim.snapshot().rightDoorsOpen)

        // Open only LEFT door
        sim.toggleLeftDoors()
        repeat(10) { sim.step(0.05f) }
        assertTrue(sim.snapshot().leftDoorsOpen)
        assertFalse(sim.snapshot().rightDoorsOpen)
        assertTrue(sim.snapshot().leftDoorOpenProgress > 0.2f)
        assertEquals(0f, sim.snapshot().rightDoorOpenProgress, 0.001f)
        assertTrue(sim.snapshot().doorInterlockActive)

        // Power must be blocked while door interlock is active
        sim.setPowerNotch(4)
        assertEquals(0, sim.snapshot().powerNotch)

        // Close LEFT door, still blocked until fully shut (< 0.04)
        sim.toggleLeftDoors()
        assertFalse(sim.snapshot().leftDoorsOpen)
        assertTrue("Interlock stays engaged while door still sliding shut", sim.snapshot().doorInterlockActive)

        repeat(30) { sim.step(0.05f) }
        assertFalse(sim.snapshot().doorInterlockActive)
        sim.setPowerNotch(3)
        assertEquals(3, sim.snapshot().powerNotch)
    }
}
