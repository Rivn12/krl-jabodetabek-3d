package id.krlsim.bogor3d.simulation

import id.krlsim.bogor3d.model.BlockSignal
import id.krlsim.bogor3d.model.LevelCrossing
import id.krlsim.bogor3d.model.PlatformSide
import id.krlsim.bogor3d.model.ScheduledStop
import id.krlsim.bogor3d.model.SpeedZone
import id.krlsim.bogor3d.model.Station
import id.krlsim.bogor3d.model.StationStyle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Authentic KAI Commuter Red Line (Lin Bogor: B01 Jakarta Kota -> B26 Bogor) corridor.
 * Every station's distanceMeters is sourced directly from TrackSpline's exact 3D GPS arc-length
 * so 3D world geometry, train consists, stopping markers, and HUD distances align 1:1.
 */
object BogorLineRoute {

    val TOTAL_LENGTH_METERS: Float = TrackSpline.totalLengthMeters

    private fun sOf(code: String): Float = TrackSpline.distanceForCode(code)

    val stations: List<Station> = listOf(
        Station(0, "B01", "Jakarta Kota", sOf("B01"), 4f, isElevated = false, isInterchange = true, dwellSeconds = 20f,
            latitude = -6.13761, longitude = 106.81319, style = StationStyle.JAKARTA_KOTA_TERMINUS, trackCount = 11,
            accentRgb = floatArrayOf(0.84f, 0.14f, 0.18f)),
        Station(1, "B02", "Jayakarta", sOf("B02"), 13f, isElevated = true,
            latitude = -6.14129, longitude = 106.82313, style = StationStyle.ELEVATED_1992, trackCount = 2,
            accentRgb = floatArrayOf(0.92f, 0.24f, 0.56f)),
        Station(2, "B03", "Mangga Besar", sOf("B03"), 14f, isElevated = true,
            latitude = -6.14968, longitude = 106.82703, style = StationStyle.ELEVATED_1992, trackCount = 2,
            accentRgb = floatArrayOf(0.95f, 0.48f, 0.12f)),
        Station(3, "B04", "Sawah Besar", sOf("B04"), 15f, isElevated = true,
            latitude = -6.16067, longitude = 106.82764, style = StationStyle.ELEVATED_1992, trackCount = 2,
            accentRgb = floatArrayOf(0.76f, 0.54f, 0.82f)),
        Station(4, "B05", "Juanda", sOf("B05"), 15f, isElevated = true,
            latitude = -6.16663, longitude = 106.83045, style = StationStyle.ELEVATED_1992, trackCount = 2,
            accentRgb = floatArrayOf(0.18f, 0.56f, 0.88f)),
        Station(5, "B07", "Gondangdia", sOf("B07"), 17f, isElevated = true,
            latitude = -6.18574, longitude = 106.83115, style = StationStyle.ELEVATED_1992, trackCount = 2,
            accentRgb = floatArrayOf(0.14f, 0.62f, 0.46f)),
        Station(6, "B08", "Cikini", sOf("B08"), 20f, isElevated = true,
            latitude = -6.19850, longitude = 106.84130, style = StationStyle.ELEVATED_1992, trackCount = 2,
            accentRgb = floatArrayOf(0.62f, 0.42f, 0.28f)),
        Station(7, "B09", "Manggarai", sOf("B09"), 24f, isElevated = true, isInterchange = true, dwellSeconds = 35f,
            latitude = -6.20990, longitude = 106.85022, style = StationStyle.MANGGARAI_MEGA_HUB, trackCount = 4,
            accentRgb = floatArrayOf(0.84f, 0.14f, 0.18f)),
        Station(8, "B10", "Tebet", sOf("B10"), 17f, isElevated = false,
            latitude = -6.22611, longitude = 106.85611, style = StationStyle.AT_GRADE_SIDE_MODERN, trackCount = 2),
        Station(9, "B11", "Cawang", sOf("B11"), 20f, isElevated = false, isInterchange = true,
            latitude = -6.24240, longitude = 106.85880, style = StationStyle.CAWANG_OVERPASS, trackCount = 2),
        Station(10, "B12", "Duren Kalibata", sOf("B12"), 26f, isElevated = false,
            latitude = -6.25361, longitude = 106.85306, style = StationStyle.AT_GRADE_SIDE_MODERN, trackCount = 2),
        Station(11, "B13", "Pasar Minggu Baru", sOf("B13"), 29f, isElevated = false,
            latitude = -6.26306, longitude = 106.85160, style = StationStyle.AT_GRADE_SIDE_MODERN, trackCount = 2),
        Station(12, "B14", "Pasar Minggu", sOf("B14"), 36f, isElevated = false,
            latitude = -6.28421, longitude = 106.84457, style = StationStyle.AT_GRADE_JPO, trackCount = 2),
        Station(13, "B15", "Tanjung Barat", sOf("B15"), 44f, isElevated = false,
            latitude = -6.30791, longitude = 106.83882, style = StationStyle.TANJUNG_BARAT_TOD, trackCount = 2),
        Station(14, "B16", "Lenteng Agung", sOf("B16"), 57f, isElevated = false,
            latitude = -6.32667, longitude = 106.83222, style = StationStyle.AT_GRADE_SIDE_MODERN, trackCount = 2),
        Station(15, "B17", "Univ. Pancasila", sOf("B17"), 57f, isElevated = false,
            latitude = -6.33583, longitude = 106.83417, style = StationStyle.AT_GRADE_SIDE_MODERN, trackCount = 2),
        Station(16, "B18", "Univ. Indonesia", sOf("B18"), 69f, isElevated = false,
            latitude = -6.36075, longitude = 106.83174, style = StationStyle.UI_CAMPUS_FOREST, trackCount = 2,
            accentRgb = floatArrayOf(0.96f, 0.80f, 0.10f)),
        Station(17, "B19", "Pondok Cina", sOf("B19"), 74f, isElevated = false,
            latitude = -6.36906, longitude = 106.83208, style = StationStyle.PONDOK_CINA_CONCOURSE, trackCount = 2),
        Station(18, "B20", "Depok Baru", sOf("B20"), 93f, isElevated = false, isInterchange = true,
            latitude = -6.39104, longitude = 106.82168, style = StationStyle.MULTI_TRACK_ISLAND, trackCount = 3),
        Station(19, "B21", "Depok", sOf("B21"), 93f, isElevated = false, isInterchange = true, dwellSeconds = 30f,
            latitude = -6.40481, longitude = 106.81704, style = StationStyle.DEPOK_HUB_YARD, trackCount = 4),
        Station(20, "B22", "Citayam", sOf("B22"), 120f, isElevated = false, isInterchange = true, dwellSeconds = 28f,
            latitude = -6.44882, longitude = 106.80245, style = StationStyle.CITAYAM_JUNCTION, trackCount = 3),
        Station(21, "B23", "Bojonggede", sOf("B23"), 140f, isElevated = false,
            latitude = -6.49320, longitude = 106.79506, style = StationStyle.AT_GRADE_JPO, trackCount = 3),
        Station(22, "B24", "Cilebut", sOf("B24"), 171f, isElevated = false,
            latitude = -6.53058, longitude = 106.80061, style = StationStyle.MULTI_TRACK_ISLAND, trackCount = 2),
        Station(23, "B26", "Bogor", sOf("B26"), 246f, isElevated = false, isInterchange = true, dwellSeconds = 30f,
            latitude = -6.59558, longitude = 106.79043, style = StationStyle.BOGOR_COLONIAL_TERMINUS, trackCount = 8)
    )

    val passThroughLandmarks: List<Station> = listOf(
        Station(
            index = -1,
            code = "GMR",
            name = "Gambir (Langsung)",
            distanceMeters = sOf("GMR"),
            elevationMeters = 16f,
            isElevated = true,
            isInterchange = true,
            platformSide = PlatformSide.BOTH,
            dwellSeconds = 0f,
            isPassThrough = true,
            latitude = -6.17657,
            longitude = 106.83059,
            style = StationStyle.GAMBIR_JOGLO,
            trackCount = 4,
            accentRgb = floatArrayOf(0.14f, 0.52f, 0.30f)
        )
    )

    val allTrackStructures: List<Station> = (stations + passThroughLandmarks).sortedBy { it.distanceMeters }

    // Anchor key landmarks dynamically to exact arc-length station positions
    val viaductStartMeters: Float = sOf("B02") - 620f
    val viaductEndMeters: Float = sOf("B09") + 550f
    val jorrOverpassMeters: Float = sOf("B15") - 360f
    val dipoDepokStartMeters: Float = sOf("B21") + 780f
    val dipoDepokEndMeters: Float = sOf("B21") + 1_780f
    val namboSplitMeters: Float = sOf("B22") + 460f
    val gambirMeters: Float = sOf("GMR")
    val uiStartMeters: Float = sOf("B18") - 1_200f
    val uiEndMeters: Float = sOf("B19") + 850f
    val lentengStartMeters: Float = sOf("B14") + 450f
    val lentengEndMeters: Float = sOf("B17") + 900f

    val speedZones: List<SpeedZone> = listOf(
        SpeedZone(0f, 450f, 45),
        SpeedZone(450f, sOf("B08") + 300f, 80),
        SpeedZone(sOf("B08") + 300f, sOf("B09") + 750f, 60),
        SpeedZone(sOf("B09") + 750f, sOf("B14") - 200f, 75),
        SpeedZone(sOf("B14") - 200f, sOf("B15") - 100f, 80),
        SpeedZone(sOf("B15") - 100f, sOf("B20") - 300f, 75),
        SpeedZone(sOf("B20") - 300f, sOf("B21") + 1_200f, 60),
        SpeedZone(sOf("B21") + 1_200f, sOf("B24") - 350f, 80),
        SpeedZone(sOf("B24") - 350f, TOTAL_LENGTH_METERS - 950f, 70),
        SpeedZone(TOTAL_LENGTH_METERS - 950f, TOTAL_LENGTH_METERS, 40)
    )

    val levelCrossings: List<LevelCrossing> = listOf(
        LevelCrossing("PJL Tebet", sOf("B10") - 320f),
        LevelCrossing("PJL Kalibata", sOf("B12") - 420f),
        LevelCrossing("PJL Pasar Minggu", sOf("B14") - 380f),
        LevelCrossing("PJL Tanjung Barat", sOf("B15") - 760f),
        LevelCrossing("PJL Lenteng Agung", sOf("B16") - 580f),
        LevelCrossing("PJL Pondok Cina", sOf("B19") + 420f),
        LevelCrossing("PJL Dewi Sartika Depok", sOf("B20") + 380f),
        LevelCrossing("PJL Citayam", sOf("B22") - 420f),
        LevelCrossing("PJL Bojonggede", sOf("B23") - 420f),
        LevelCrossing("PJL Cilebut", sOf("B24") - 420f),
        LevelCrossing("PJL Kebon Pedes", TOTAL_LENGTH_METERS - 2_100f)
    )

    val signals: List<BlockSignal> = buildSignals()

    private fun buildSignals(): List<BlockSignal> {
        val result = mutableListOf<BlockSignal>()
        var nextId = 1
        for (i in 0 until stations.size - 1) {
            val stA = stations[i]
            val stB = stations[i + 1]
            val starterPos = stA.distanceMeters + 125f
            if (starterPos < stB.distanceMeters - 250f) {
                result += BlockSignal(nextId++, starterPos, isStationStarter = true)
            }
            var cursor = stA.distanceMeters + 950f
            while (cursor < stB.distanceMeters - 360f) {
                result += BlockSignal(nextId++, cursor, isStationStarter = false)
                cursor += 900f
            }
            val homePos = stB.distanceMeters - 240f
            if (homePos > starterPos + 220f) {
                result += BlockSignal(nextId++, homePos, isStationStarter = false)
            }
        }
        return result.sortedBy { it.distanceMeters }
    }

    fun speedLimitAt(distanceMeters: Float): Int {
        val clamped = distanceMeters.coerceIn(0f, TOTAL_LENGTH_METERS)
        return speedZones.firstOrNull { clamped >= it.startMeters && clamped <= it.endMeters }?.limitKmh ?: 70
    }

    fun upcomingSpeedLimit(distanceMeters: Float, direction: Int): Pair<Int, Float>? {
        val currentLimit = speedLimitAt(distanceMeters)
        if (direction >= 0) {
            val ahead = speedZones.firstOrNull { it.startMeters > distanceMeters && it.limitKmh != currentLimit }
            return ahead?.let { it.limitKmh to (it.startMeters - distanceMeters) }
        } else {
            val ahead = speedZones.lastOrNull { it.endMeters < distanceMeters && it.limitKmh != currentLimit }
            return ahead?.let { it.limitKmh to (distanceMeters - it.endMeters) }
        }
    }

    fun isElevatedAt(distanceMeters: Float): Boolean {
        return distanceMeters in viaductStartMeters..viaductEndMeters
    }

    fun buildSchedule(
        startStationIndex: Int,
        endStationIndex: Int,
        startDepartureSec: Float
    ): List<ScheduledStop> {
        val safeStart = startStationIndex.coerceIn(0, stations.lastIndex)
        val safeEnd = endStationIndex.coerceIn(0, stations.lastIndex)
        val indices = if (safeStart <= safeEnd) {
            (safeStart..safeEnd).toList()
        } else {
            (safeStart downTo safeEnd).toList()
        }

        val schedule = mutableListOf<ScheduledStop>()
        var cursorTime = startDepartureSec
        for ((pos, idx) in indices.withIndex()) {
            val station = stations[idx]
            if (pos == 0) {
                schedule += ScheduledStop(
                    station = station,
                    arrivalTimeSec = startDepartureSec - 25f,
                    departureTimeSec = startDepartureSec
                )
            } else {
                val prevStation = stations[indices[pos - 1]]
                val segmentDist = abs(station.distanceMeters - prevStation.distanceMeters)
                val midDist = (station.distanceMeters + prevStation.distanceMeters) * 0.5f
                val limitMps = (speedLimitAt(midDist) / 3.6f) * 0.78f
                val runSeconds = max(65f, (segmentDist / limitMps) + 32f)
                val arrival = cursorTime + runSeconds
                val dwell = if (pos == indices.lastIndex) 0f else station.dwellSeconds
                val departure = arrival + dwell
                schedule += ScheduledStop(
                    station = station,
                    arrivalTimeSec = arrival,
                    departureTimeSec = departure
                )
                cursorTime = departure
            }
        }
        return schedule
    }

    fun formatClock(timeSeconds: Float): String {
        val normalized = ((timeSeconds.roundToInt() % 86400) + 86400) % 86400
        val h = normalized / 3600
        val m = (normalized % 3600) / 60
        val s = normalized % 60
        return String.format("%02d:%02d:%02d", h, m, s)
    }

    fun formatClockShort(timeSeconds: Float): String {
        val normalized = ((timeSeconds.roundToInt() % 86400) + 86400) % 86400
        val h = normalized / 3600
        val m = (normalized % 3600) / 60
        return String.format("%02d:%02d", h, m)
    }
}
