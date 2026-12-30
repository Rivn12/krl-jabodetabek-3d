package id.krlsim.bogor3d.simulation

import id.krlsim.bogor3d.model.AppScreen
import id.krlsim.bogor3d.model.AudioCue
import id.krlsim.bogor3d.model.CabLamps
import id.krlsim.bogor3d.model.CameraMode
import id.krlsim.bogor3d.model.NpcTrainState
import id.krlsim.bogor3d.model.PlatformSide
import id.krlsim.bogor3d.model.RailCondition
import id.krlsim.bogor3d.model.Reverser
import id.krlsim.bogor3d.model.ScheduledStop
import id.krlsim.bogor3d.model.SignalAspect
import id.krlsim.bogor3d.model.SimSettings
import id.krlsim.bogor3d.model.SimSnapshot
import id.krlsim.bogor3d.model.StopRecord
import id.krlsim.bogor3d.model.TrainCatalog
import id.krlsim.bogor3d.model.TripConfig
import id.krlsim.bogor3d.model.WeatherType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/**
 * Core real-time KRL commuter train physics, signaling, timetable, doors,
 * vigilance, NPC traffic, and scoring simulation engine.
 * Designed to be unit-testable on JVM without Android framework dependencies.
 */
class TrainSimulation {

    companion object {
        const val STOP_TOLERANCE_METERS = 8.0f
        const val VIGILANCE_INTERVAL_SEC = 38.0f
        const val VIGILANCE_WARNING_SEC = 7.0f
        private const val GRAVITY = 9.81f
        private const val MAX_DT = 0.05f
    }

    private val lock = Any()

    private var screen: AppScreen = AppScreen.MENU
    private var isPaused: Boolean = false

    private var config: TripConfig = TripConfig()
    private var settings: SimSettings = SimSettings()
    private var schedule: List<ScheduledStop> = emptyList()
    private var nextStopIndex: Int = 1 // index in schedule list

    private var routeDirection: Int = 1 // +1 Jakarta Kota -> Bogor, -1 Bogor -> Jakarta Kota
    private var distanceMeters: Float = 0f
    private var velocityMps: Float = 0f // signed along routeDirection (+ = forward along route)
    private var accelerationMps2: Float = 0f
    private var simTimeSeconds: Float = 60780f

    private var reverser: Reverser = Reverser.FORWARD
    private var powerNotch: Int = 0 // 0..5
    private var brakeNotch: Int = 0 // 0..8 (8 = EB)
    private var brakePressureBar: Float = 2.6f
    private var emergencyLocked: Boolean = false
    private var hornActive: Boolean = false

    private var doorsOpen: Boolean = true
    private var doorOpenProgress: Float = 1f
    private var leftDoorsOpen: Boolean = true
    private var rightDoorsOpen: Boolean = true
    private var leftDoorOpenProgress: Float = 1f
    private var rightDoorOpenProgress: Float = 1f
    private var lastStopAccuracyMeters: Float? = null
    private var lastStopRating: String = ""
    private var dwellRemainingSec: Float = 0f
    private var waitingDepartureClearance: Boolean = false
    private var departedOrigin: Boolean = false
    private var tripCompleted: Boolean = false

    private var cameraMode: CameraMode = CameraMode.CAB
    private var vigilanceIdleTimer: Float = 0f
    private var vigilanceAlertActive: Boolean = false
    private var vigilanceCountdownSec: Float = VIGILANCE_WARNING_SEC

    private var wheelSlipActive: Boolean = false
    private var atsActive: Boolean = false
    private var swayPhase: Float = 0f
    private var cabSwayRollRad: Float = 0f
    private var cabPitchRad: Float = 0f
    private var wiperPhase: Float = 0f
    private var wiperAngleRad: Float = 0f

    private var score: Int = 100
    private var spadCount: Int = 0
    private var overspeedSeconds: Float = 0f
    private var lastSpadSignalId: Int = -1
    private val stopRecords = mutableListOf<StopRecord>()

    private val npcTrains = mutableListOf<NpcTrainState>()
    private var npcNextId: Int = 1

    private var audioCueCounter: Int = 0
    private var lastAudioCue: AudioCue = AudioCue.NONE
    private var measuredFps: Int = 60

    @Volatile
    private var cachedSnapshot: SimSnapshot = buildSnapshotLocked()

    init {
        setupMenuPreview()
    }

    fun setupMenuPreview() = synchronized(lock) {
        config = TripConfig()
        schedule = BogorLineRoute.buildSchedule(
            config.startStationIndex,
            config.endStationIndex,
            config.startTimeSeconds
        )
        screen = AppScreen.MENU
        isPaused = false
        routeDirection = 1
        distanceMeters = 0f
        velocityMps = 0f
        accelerationMps2 = 0f
        simTimeSeconds = config.startTimeSeconds
        reverser = Reverser.FORWARD
        powerNotch = 0
        brakeNotch = 3
        brakePressureBar = 2.2f
        emergencyLocked = false
        leftDoorsOpen = true
        rightDoorsOpen = true
        leftDoorOpenProgress = 1f
        rightDoorOpenProgress = 1f
        doorsOpen = true
        doorOpenProgress = 1f
        lastStopAccuracyMeters = null
        lastStopRating = ""
        cameraMode = CameraMode.EXTERIOR
        seedNpcTrainsLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    fun startTrip(tripConfig: TripConfig) = synchronized(lock) {
        val safeStart = tripConfig.startStationIndex.coerceIn(0, BogorLineRoute.stations.lastIndex)
        var safeEnd = tripConfig.endStationIndex.coerceIn(0, BogorLineRoute.stations.lastIndex)
        if (safeStart == safeEnd) {
            safeEnd = if (safeStart < BogorLineRoute.stations.lastIndex) BogorLineRoute.stations.lastIndex else 0
        }

        config = tripConfig.copy(startStationIndex = safeStart, endStationIndex = safeEnd)
        routeDirection = if (safeEnd > safeStart) 1 else -1
        schedule = BogorLineRoute.buildSchedule(safeStart, safeEnd, config.startTimeSeconds)

        screen = AppScreen.DRIVING
        isPaused = false
        tripCompleted = false
        nextStopIndex = 1
        distanceMeters = BogorLineRoute.stations[safeStart].distanceMeters
        velocityMps = 0f
        accelerationMps2 = 0f
        simTimeSeconds = config.startTimeSeconds - 4f // 4s before departure signal
        reverser = Reverser.FORWARD
        powerNotch = 0
        brakeNotch = 0
        brakePressureBar = 0f
        emergencyLocked = false
        hornActive = false
        leftDoorsOpen = false
        rightDoorsOpen = false
        leftDoorOpenProgress = 0f
        rightDoorOpenProgress = 0f
        doorsOpen = false
        doorOpenProgress = 0f
        lastStopAccuracyMeters = null
        lastStopRating = ""
        dwellRemainingSec = 0f
        waitingDepartureClearance = false
        departedOrigin = false
        cameraMode = CameraMode.CAB

        vigilanceIdleTimer = 0f
        vigilanceAlertActive = false
        vigilanceCountdownSec = VIGILANCE_WARNING_SEC
        wheelSlipActive = false
        atsActive = false
        lastSpadSignalId = -1

        score = 100
        spadCount = 0
        overspeedSeconds = 0f
        stopRecords.clear()

        seedNpcTrainsLocked()
        triggerAudioCueLocked(AudioCue.DEPARTURE_BELL)
        cachedSnapshot = buildSnapshotLocked()
    }

    fun updateSettings(newSettings: SimSettings) = synchronized(lock) {
        settings = newSettings
        if (!settings.vigilanceEnabled) {
            vigilanceAlertActive = false
            vigilanceIdleTimer = 0f
            vigilanceCountdownSec = VIGILANCE_WARNING_SEC
        }
        cachedSnapshot = buildSnapshotLocked()
    }

    fun getSettings(): SimSettings = synchronized(lock) { settings }

    fun setWeather(weather: WeatherType) = synchronized(lock) {
        val autoRail = when (weather) {
            WeatherType.HUJAN -> RailCondition.BASAH
            WeatherType.KABUT -> RailCondition.KERING
            WeatherType.CERAH -> RailCondition.KERING
        }
        config = config.copy(weather = weather, railCondition = autoRail)
        cachedSnapshot = buildSnapshotLocked()
    }

    fun setRailCondition(railCondition: RailCondition) = synchronized(lock) {
        config = config.copy(railCondition = railCondition)
        cachedSnapshot = buildSnapshotLocked()
    }

    fun setPaused(paused: Boolean) = synchronized(lock) {
        if (screen == AppScreen.DRIVING) {
            isPaused = paused
            if (paused) hornActive = false
            cachedSnapshot = buildSnapshotLocked()
        }
    }

    fun returnToMenu() = synchronized(lock) {
        hornActive = false
        setupMenuPreview()
    }

    fun restartFromCurrentStop() = synchronized(lock) {
        if (schedule.isEmpty()) return@synchronized
        val prevIdx = (nextStopIndex - 1).coerceIn(0, schedule.lastIndex)
        val stop = schedule[prevIdx]
        distanceMeters = stop.station.distanceMeters
        velocityMps = 0f
        accelerationMps2 = 0f
        powerNotch = 0
        brakeNotch = 0
        brakePressureBar = 0f
        emergencyLocked = false
        reverser = Reverser.FORWARD
        leftDoorsOpen = false
        rightDoorsOpen = false
        leftDoorOpenProgress = 0f
        rightDoorOpenProgress = 0f
        doorsOpen = false
        doorOpenProgress = 0f
        lastStopAccuracyMeters = null
        lastStopRating = ""
        dwellRemainingSec = 0f
        isPaused = false
        cachedSnapshot = buildSnapshotLocked()
    }

    fun setCameraMode(mode: CameraMode) = synchronized(lock) {
        cameraMode = mode
        cachedSnapshot = buildSnapshotLocked()
    }

    fun toggleLeftDoors() = synchronized(lock) {
        if (screen != AppScreen.DRIVING || isPaused) return@synchronized
        if (leftDoorsOpen) {
            leftDoorsOpen = false
            syncDoorSummaryLocked()
            if (!doorsOpen) triggerAudioCueLocked(AudioCue.DOOR_CLOSE)
        } else if (abs(velocityMps) < 0.25f && !emergencyLocked) {
            leftDoorsOpen = true
            powerNotch = 0
            syncDoorSummaryLocked()
            triggerAudioCueLocked(AudioCue.DOOR_OPEN)
        }
        resetVigilanceLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    fun toggleRightDoors() = synchronized(lock) {
        if (screen != AppScreen.DRIVING || isPaused) return@synchronized
        if (rightDoorsOpen) {
            rightDoorsOpen = false
            syncDoorSummaryLocked()
            if (!doorsOpen) triggerAudioCueLocked(AudioCue.DOOR_CLOSE)
        } else if (abs(velocityMps) < 0.25f && !emergencyLocked) {
            rightDoorsOpen = true
            powerNotch = 0
            syncDoorSummaryLocked()
            triggerAudioCueLocked(AudioCue.DOOR_OPEN)
        }
        resetVigilanceLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    private fun isDoorInterlockEngaged(): Boolean =
        leftDoorsOpen || rightDoorsOpen || leftDoorOpenProgress > 0.04f || rightDoorOpenProgress > 0.04f

    private fun syncDoorSummaryLocked() {
        doorsOpen = leftDoorsOpen || rightDoorsOpen
        doorOpenProgress = max(leftDoorOpenProgress, rightDoorOpenProgress)
    }

    private fun resolveDoorSideForDirection(platformSide: PlatformSide): PlatformSide {
        if (routeDirection >= 0) return platformSide
        return when (platformSide) {
            PlatformSide.LEFT -> PlatformSide.RIGHT
            PlatformSide.RIGHT -> PlatformSide.LEFT
            PlatformSide.BOTH -> PlatformSide.BOTH
        }
    }

    fun setPowerNotch(notch: Int) = synchronized(lock) {
        val target = notch.coerceIn(0, 5)
        if (emergencyLocked) return@synchronized
        if (isDoorInterlockEngaged() && target > 0) return@synchronized
        if (target > 0) {
            brakeNotch = 0
        }
        powerNotch = target
        resetVigilanceLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    fun setBrakeNotch(notch: Int) = synchronized(lock) {
        val target = notch.coerceIn(0, 8)
        if (emergencyLocked && target < 8) {
            // EB can only be released via setNeutral() when stopped
            return@synchronized
        }
        if (target > 0) {
            powerNotch = 0
        }
        val prevBrake = brakeNotch
        brakeNotch = target
        if (target == 8) {
            emergencyLocked = true
            triggerAudioCueLocked(AudioCue.EMERGENCY_BRAKE)
        } else if (target > prevBrake && prevBrake == 0) {
            triggerAudioCueLocked(AudioCue.BRAKE_APPLY)
        }
        resetVigilanceLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    fun stepUpControl() = synchronized(lock) {
        if (emergencyLocked) return@synchronized
        if (brakeNotch > 0) {
            setBrakeNotch(brakeNotch - 1)
        } else {
            setPowerNotch(powerNotch + 1)
        }
    }

    fun stepDownControl() = synchronized(lock) {
        if (powerNotch > 0) {
            setPowerNotch(powerNotch - 1)
        } else {
            setBrakeNotch(brakeNotch + 1)
        }
    }

    fun setNeutral() = synchronized(lock) {
        if (emergencyLocked) {
            if (abs(velocityMps) < 0.15f) {
                emergencyLocked = false
                brakeNotch = 0
                powerNotch = 0
                atsActive = false
            }
        } else {
            powerNotch = 0
            brakeNotch = 0
        }
        resetVigilanceLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    fun triggerEmergencyBrake() = synchronized(lock) {
        powerNotch = 0
        brakeNotch = 8
        emergencyLocked = true
        triggerAudioCueLocked(AudioCue.EMERGENCY_BRAKE)
        cachedSnapshot = buildSnapshotLocked()
    }

    fun setReverser(newReverser: Reverser) = synchronized(lock) {
        if (abs(velocityMps) < 0.15f) {
            reverser = newReverser
            resetVigilanceLocked()
            cachedSnapshot = buildSnapshotLocked()
        }
    }

    fun setHorn(active: Boolean) = synchronized(lock) {
        hornActive = active
        if (active) resetVigilanceLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    fun acknowledgeVigilance() = synchronized(lock) {
        resetVigilanceLocked()
        cachedSnapshot = buildSnapshotLocked()
    }

    fun skipDwellTime() = synchronized(lock) {
        if (doorsOpen && dwellRemainingSec > 1.5f) {
            simTimeSeconds += (dwellRemainingSec - 1.0f)
            dwellRemainingSec = 1.0f
            cachedSnapshot = buildSnapshotLocked()
        }
    }

    fun reportFps(fps: Int) {
        measuredFps = fps
    }

    fun snapshot(): SimSnapshot = cachedSnapshot

    fun step(rawDtSeconds: Float) = synchronized(lock) {
        val dt = rawDtSeconds.coerceIn(0.001f, MAX_DT)

        // Animate NPC trains & subtle environment even on Menu screen
        updateNpcTrainsLocked(dt)

        if (screen != AppScreen.DRIVING || isPaused || tripCompleted) {
            cachedSnapshot = buildSnapshotLocked()
            return@synchronized
        }

        simTimeSeconds += dt

        // Update windshield wiper
        if (config.weather == WeatherType.HUJAN && settings.wiperEnabled) {
            wiperPhase += dt * 3.8f
            wiperAngleRad = sin(wiperPhase) * 0.65f
        } else {
            wiperAngleRad *= (1f - min(1f, dt * 6f))
        }

        // Update doors & station dwell
        updateDoorsAndDwellLocked(dt)

        // Compute physics forces
        updateTrainPhysicsLocked(dt)

        // Check signals, speed limits, vigilance
        updateSafetySystemsLocked(dt)

        // Check station arrival / stopping zone
        updateStationStopCheckLocked()

        cachedSnapshot = buildSnapshotLocked()
    }

    private fun updateDoorsAndDwellLocked(dt: Float) {
        val targetLeft = if (leftDoorsOpen) 1f else 0f
        if (leftDoorOpenProgress < targetLeft) {
            leftDoorOpenProgress = min(1f, leftDoorOpenProgress + dt * 1.15f)
        } else if (leftDoorOpenProgress > targetLeft) {
            leftDoorOpenProgress = max(0f, leftDoorOpenProgress - dt * 1.15f)
        }

        val targetRight = if (rightDoorsOpen) 1f else 0f
        if (rightDoorOpenProgress < targetRight) {
            rightDoorOpenProgress = min(1f, rightDoorOpenProgress + dt * 1.15f)
        } else if (rightDoorOpenProgress > targetRight) {
            rightDoorOpenProgress = max(0f, rightDoorOpenProgress - dt * 1.15f)
        }
        syncDoorSummaryLocked()

        if (doorsOpen && dwellRemainingSec > 0f) {
            dwellRemainingSec = max(0f, dwellRemainingSec - dt)
            if (dwellRemainingSec <= 0f) {
                leftDoorsOpen = false
                rightDoorsOpen = false
                syncDoorSummaryLocked()
                waitingDepartureClearance = false
                triggerAudioCueLocked(AudioCue.DOOR_CLOSE)
                // Advance nextStopIndex to following station
                if (nextStopIndex < schedule.lastIndex) {
                    nextStopIndex++
                }
            }
        }
    }

    private fun updateTrainPhysicsLocked(dt: Float) {
        val spec = config.trainSpec
        val massKg = spec.massTons * 1000f
        val pose = TrackSpline.sample(distanceMeters)

        // Track grade projected onto route direction (+grade means uphill in travel direction)
        val effectiveGrade = pose.grade * routeDirection
        val absSpeed = abs(velocityMps)
        val travelSign = if (reverser == Reverser.FORWARD) 1f else -1f
        val interlock = isDoorInterlockEngaged()

        // Electro-pneumatic brake cylinder target pressure (0..5 bar)
        val targetBrakeBar = when {
            brakeNotch == 8 -> 5.0f
            brakeNotch > 0 -> 0.65f + (brakeNotch - 1) * 0.56f
            interlock -> 2.8f // door interlock holding brake
            else -> 0f
        }
        val brakeRate = if (targetBrakeBar > brakePressureBar) 3.8f else 3.2f
        brakePressureBar += (targetBrakeBar - brakePressureBar) * min(1f, dt * brakeRate)

        // Tractive force from master controller power notch
        val adhesion = config.railCondition.adhesionMultiplier
        var tractionForceN = 0f
        wheelSlipActive = false

        if (powerNotch > 0 && brakeNotch == 0 && !emergencyLocked && !interlock) {
            val notchFraction = powerNotch / 5f
            val speedKmh = absSpeed * 3.6f
            // Constant-torque up to ~38 km/h, then constant-power taper
            val maxTeN = spec.maxTractiveEffortKn * 1000f * notchFraction
            val powerCapN = if (absSpeed > 2.0f) (spec.maxPowerKw * 1000f * notchFraction) / absSpeed else maxTeN
            var rawForce = min(maxTeN, powerCapN)

            // Taper near max design speed
            if (speedKmh > spec.maxSpeedKmh - 8f) {
                val taper = ((spec.maxSpeedKmh - speedKmh) / 8f).coerceIn(0f, 1f)
                rawForce *= taper
            }

            // Adhesion limit check (dry rail handles P5 cleanly; wet/slippery rails slip on high notch)
            val adhesionLimitN = spec.maxTractiveEffortKn * 1000f * adhesion * 1.08f
            if (rawForce > adhesionLimitN && absSpeed > 0.5f) {
                wheelSlipActive = true
                rawForce = adhesionLimitN * 0.84f
            }

            tractionForceN = rawForce * travelSign
        }

        // Braking deceleration (opposes current velocity)
        val brakeAccelMag = when {
            brakeNotch == 8 -> spec.emergencyBrakeMps2 * (0.72f + 0.28f * adhesion)
            brakePressureBar > 0.05f -> (brakePressureBar / 4.2f) * spec.maxServiceBrakeMps2 * (0.78f + 0.22f * adhesion)
            else -> 0f
        }
        if (brakeNotch >= 6 && adhesion < 0.7f && absSpeed > 6f) {
            wheelSlipActive = true
        }

        // Davis rolling + aerodynamic resistance (N)
        val dragN = (14.0f * spec.massTons) + (0.28f * spec.massTons * absSpeed) + (8.6f * absSpeed * absSpeed)

        // Gravitational grade force (N)
        val gradeForceN = -massKg * GRAVITY * effectiveGrade

        // Net non-brake acceleration
        val driveAccel = (tractionForceN + gradeForceN) / massKg

        // Apply drag and brakes opposing motion
        var netAccel: Float
        if (absSpeed > 0.04f) {
            val motionDir = sign(velocityMps)
            val resistAccel = (dragN / massKg) + brakeAccelMag
            netAccel = driveAccel - motionDir * resistAccel

            val nextVel = velocityMps + netAccel * dt
            // Prevent brake/drag from reversing direction through zero
            if (sign(nextVel) != motionDir && abs(tractionForceN) < 1f) {
                velocityMps = 0f
                accelerationMps2 = 0f
            } else {
                velocityMps = nextVel
                accelerationMps2 = netAccel
            }
        } else {
            // Static friction & holding brake when starting from standstill
            val staticHoldAccel = (dragN / massKg) + brakeAccelMag + 0.02f
            if (abs(driveAccel) <= staticHoldAccel || doorsOpen) {
                velocityMps = 0f
                accelerationMps2 = 0f
            } else {
                netAccel = driveAccel - sign(driveAccel) * staticHoldAccel
                velocityMps += netAccel * dt
                accelerationMps2 = netAccel
            }
        }

        // Hard clamp to safe physical limits & track end buffers
        val maxMps = (spec.maxSpeedKmh + 8f) / 3.6f
        velocityMps = velocityMps.coerceIn(-12f, maxMps)

        val deltaS = velocityMps * routeDirection * dt
        distanceMeters = (distanceMeters + deltaS).coerceIn(-15f, BogorLineRoute.TOTAL_LENGTH_METERS + 15f)

        // Track buffer stop safety
        if ((distanceMeters <= -14.5f && routeDirection * velocityMps < 0f) ||
            (distanceMeters >= BogorLineRoute.TOTAL_LENGTH_METERS + 14.5f && routeDirection * velocityMps > 0f)
        ) {
            velocityMps = 0f
            accelerationMps2 = 0f
        }

        if (!departedOrigin && abs(distanceMeters - schedule.first().station.distanceMeters) > 25f) {
            departedOrigin = true
        }

        // Subtle cab sway & longitudinal braking pitch
        if (settings.trainSwayEnabled) {
            swayPhase += dt * (2.2f + abs(velocityMps) * 0.28f)
            val speedFactor = (abs(velocityMps) / 22f).coerceIn(0f, 1.1f)
            val targetRoll = (sin(swayPhase) * 0.0085f + sin(swayPhase * 2.3f) * 0.003f) * speedFactor +
                (pose.curvature * velocityMps * velocityMps * 0.015f).coerceIn(-0.025f, 0.025f)
            val targetPitch = (accelerationMps2 * 0.012f).coerceIn(-0.022f, 0.018f)
            cabSwayRollRad += (targetRoll - cabSwayRollRad) * min(1f, dt * 6f)
            cabPitchRad += (targetPitch - cabPitchRad) * min(1f, dt * 5f)
        } else {
            cabSwayRollRad = 0f
            cabPitchRad = 0f
        }
    }

    private fun updateSafetySystemsLocked(dt: Float) {
        val speedKmh = abs(velocityMps) * 3.6f
        val limitKmh = BogorLineRoute.speedLimitAt(distanceMeters)

        // Overspeed check
        if (speedKmh > limitKmh + 2.5f) {
            overspeedSeconds += dt
            atsActive = true
            if (speedKmh > limitKmh + 10f && !emergencyLocked) {
                score = max(0, score - 5)
                triggerEmergencyBrake()
                triggerAudioCueLocked(AudioCue.ATS_ALERT)
            }
        } else {
            atsActive = emergencyLocked
        }

        // Signal SPAD check
        val (sig, aspect, _) = findNextSignalLocked()
        if (sig != null && aspect == SignalAspect.RED) {
            val signedDist = (sig.distanceMeters - distanceMeters) * routeDirection
            if (signedDist in -6f..1.5f && speedKmh > 1f && lastSpadSignalId != sig.id) {
                lastSpadSignalId = sig.id
                spadCount++
                score = max(0, score - 15)
                triggerEmergencyBrake()
                triggerAudioCueLocked(AudioCue.ATS_ALERT)
            }
        }

        // Vigilance (Deadman) check
        if (settings.vigilanceEnabled && speedKmh > 18f && !emergencyLocked) {
            if (!vigilanceAlertActive) {
                vigilanceIdleTimer += dt
                if (vigilanceIdleTimer >= VIGILANCE_INTERVAL_SEC) {
                    vigilanceAlertActive = true
                    vigilanceCountdownSec = VIGILANCE_WARNING_SEC
                    triggerAudioCueLocked(AudioCue.VIGILANCE_BEEP)
                }
            } else {
                vigilanceCountdownSec -= dt
                if (vigilanceCountdownSec <= 0f) {
                    vigilanceAlertActive = false
                    vigilanceIdleTimer = 0f
                    score = max(0, score - 8)
                    triggerEmergencyBrake()
                }
            }
        } else if (speedKmh <= 5f) {
            vigilanceIdleTimer = 0f
            vigilanceAlertActive = false
            vigilanceCountdownSec = VIGILANCE_WARNING_SEC
        }
    }

    private fun updateStationStopCheckLocked() {
        if (doorsOpen || nextStopIndex >= schedule.size) return
        val targetStop = schedule[nextStopIndex]
        val distToStop = (targetStop.station.distanceMeters - distanceMeters) * routeDirection

        // Stopped within SF stopping zone of the scheduled station!
        if (abs(velocityMps) < 0.08f && abs(distToStop) <= STOP_TOLERANCE_METERS && !emergencyLocked) {
            val absErr = abs(distToStop)
            val deltaSec = simTimeSeconds - targetStop.arrivalTimeSec
            val (rating, pts) = when {
                absErr <= 2.0f -> "Sempurna" to 4
                absErr <= 5.0f -> "Baik" to 2
                else -> "Cukup" to 0
            }
            val punctualityPenalty = if (deltaSec > 60f) -2 else 0
            score = (score + pts + punctualityPenalty).coerceIn(0, 100)
            lastStopAccuracyMeters = distToStop
            lastStopRating = rating

            stopRecords += StopRecord(
                stationCode = targetStop.station.code,
                stationName = targetStop.station.name,
                stopErrorMeters = distToStop,
                scheduleDeltaSeconds = deltaSec,
                stopRating = rating,
                pointsAwarded = pts + punctualityPenalty
            )

            powerNotch = 0
            val side = resolveDoorSideForDirection(targetStop.station.platformSide)
            leftDoorsOpen = side == PlatformSide.LEFT || side == PlatformSide.BOTH
            rightDoorsOpen = side == PlatformSide.RIGHT || side == PlatformSide.BOTH
            syncDoorSummaryLocked()
            triggerAudioCueLocked(AudioCue.DOOR_OPEN)

            if (nextStopIndex == schedule.lastIndex) {
                // Reached final terminus!
                dwellRemainingSec = 0f
                tripCompleted = true
                screen = AppScreen.SUMMARY
            } else {
                dwellRemainingSec = targetStop.station.dwellSeconds
                waitingDepartureClearance = true
            }
        }
    }

    private fun seedNpcTrainsLocked() {
        npcTrains.clear()
        val oppositeDir = -routeDirection
        val specs = TrainCatalog.ALL
        // Distribute 6 oncoming commuter trains spaced along the 54.8 km corridor
        for (i in 0 until 6) {
            val pos = (i * 9_200f + 2_400f) % BogorLineRoute.TOTAL_LENGTH_METERS
            npcTrains += NpcTrainState(
                id = npcNextId++,
                distanceMeters = pos,
                speedMps = 15.5f + (i % 3) * 2.8f,
                direction = oppositeDir,
                carCount = 8,
                trainSpec = specs[i % specs.size]
            )
        }
    }

    private fun updateNpcTrainsLocked(dt: Float) {
        for (i in npcTrains.indices) {
            val npc = npcTrains[i]
            var nextPos = npc.distanceMeters + npc.direction * npc.speedMps * dt
            if (nextPos < -300f) nextPos = BogorLineRoute.TOTAL_LENGTH_METERS + 200f
            if (nextPos > BogorLineRoute.TOTAL_LENGTH_METERS + 300f) nextPos = -200f
            npcTrains[i] = npc.copy(distanceMeters = nextPos)
        }
    }

    private fun findNextSignalLocked(): Triple<id.krlsim.bogor3d.model.BlockSignal?, SignalAspect, Float> {
        val nextSig = if (routeDirection >= 0) {
            BogorLineRoute.signals.firstOrNull { it.distanceMeters >= distanceMeters - 2f }
        } else {
            BogorLineRoute.signals.lastOrNull { it.distanceMeters <= distanceMeters + 2f }
        }
        val targetStop = schedule.getOrNull(nextStopIndex)
        val distToFinal = if (schedule.isNotEmpty()) {
            (schedule.last().station.distanceMeters - distanceMeters) * routeDirection
        } else {
            10_000f
        }

        if (nextSig == null) {
            val aspect = if (distToFinal < 150f) SignalAspect.YELLOW else SignalAspect.GREEN
            return Triple(null, aspect, max(0f, distToFinal))
        }

        val dist = max(0f, (nextSig.distanceMeters - distanceMeters) * routeDirection)
        val isFinalApproach = targetStop != null && nextStopIndex == schedule.lastIndex &&
            abs(targetStop.station.distanceMeters - nextSig.distanceMeters) < 400f
        val aspect = when {
            doorsOpen && dist < 160f -> SignalAspect.RED
            isFinalApproach -> SignalAspect.YELLOW
            else -> SignalAspect.GREEN
        }
        return Triple(nextSig, aspect, dist)
    }

    private fun resetVigilanceLocked() {
        vigilanceIdleTimer = 0f
        vigilanceAlertActive = false
        vigilanceCountdownSec = VIGILANCE_WARNING_SEC
    }

    private fun triggerAudioCueLocked(cue: AudioCue) {
        audioCueCounter++
        lastAudioCue = cue
    }

    private fun buildSnapshotLocked(): SimSnapshot {
        val pose = TrackSpline.sample(distanceMeters)
        val speedKmh = abs(velocityMps) * 3.6f
        val limitKmh = BogorLineRoute.speedLimitAt(distanceMeters)
        val upcoming = BogorLineRoute.upcomingSpeedLimit(distanceMeters, routeDirection)
        val (_, signalAspect, distSignal) = findNextSignalLocked()

        val nextStop = schedule.getOrNull(nextStopIndex)
        val prevStop = schedule.getOrNull((nextStopIndex - 1).coerceAtLeast(0))
        val distToNextStop = if (nextStop != null) {
            (nextStop.station.distanceMeters - distanceMeters) * routeDirection
        } else 0f

        val scheduleDelta = if (nextStop != null) {
            simTimeSeconds - nextStop.arrivalTimeSec
        } else 0f

        val isOverspeed = speedKmh > limitKmh + 2.5f

        val interlock = isDoorInterlockEngaged()
        val expectedSide = nextStop?.station?.let { resolveDoorSideForDirection(it.platformSide) } ?: PlatformSide.BOTH
        val sideHint = when (expectedSide) {
            PlatformSide.LEFT -> "kiri"
            PlatformSide.RIGHT -> "kanan"
            PlatformSide.BOTH -> "kiri/kanan"
        }
        val activeSfCount = config.trainSpec.carCount.coerceIn(8, 12)

        val statusPrompt = when {
            tripCompleted -> "Perjalanan selesai"
            emergencyLocked && speedKmh > 0.5f -> "Rem Darurat aktif!"
            emergencyLocked -> "Lepas rem · Netral"
            vigilanceAlertActive -> "Tekan Vigilance (${vigilanceCountdownSec.toInt()} dtk)"
            doorsOpen && dwellRemainingSec > 0f -> "Pintu terbuka · ${dwellRemainingSec.toInt()} dtk"
            interlock -> "Interlock Pintu aktif!"
            distToNextStop < -STOP_TOLERANCE_METERS && speedKmh < 1f -> "Lewat SF $activeSfCount · Mundur (R)"
            distToNextStop in -STOP_TOLERANCE_METERS..220f -> "Berhenti di SF $activeSfCount (${nextStop?.station?.name ?: ""})"
            brakeNotch > 0 -> "Pengereman B$brakeNotch"
            powerNotch > 0 -> "Daya P$powerNotch"
            speedKmh > 0.5f -> "Meluncur"
            else -> "Izin berangkat"
        }

        val guideHint = when {
            emergencyLocked -> "Tunggu berhenti lalu tekan Netral (S) untuk reset rem darurat."
            doorsOpen -> "Door Interlock terkunci — tunggu/tutup pintu sebelum berangkat."
            interlock -> "Menunggu pintu tertutup rapat untuk melepas Interlock."
            !departedOrigin && powerNotch == 0 -> "Geser Power ke P3–P5 (atau tekan W) untuk berangkat."
            isOverspeed -> "Kecepatan melebihi batas $limitKmh km/h! Kurangi daya / rem."
            distToNextStop in 0f..450f && speedKmh > 45f -> "Mendekati ${nextStop?.station?.name} (${distToNextStop.toInt()} m) · SF $activeSfCount · Pintu $sideHint."
            distToNextStop < -STOP_TOLERANCE_METERS -> "Melewati papan SF $activeSfCount sejauh ${abs(distToNextStop).toInt()} m. Mundur perlahan."
            else -> ""
        }

        val lamps = CabLamps(
            pintu = interlock,
            daya = !emergencyLocked && !interlock,
            traksi = powerNotch > 0 && !emergencyLocked && !interlock,
            rem = brakeNotch in 1..7 || brakePressureBar > 0.4f,
            darurat = emergencyLocked,
            ats = atsActive || isOverspeed,
            slip = wheelSlipActive,
            vigilance = vigilanceAlertActive
        )

        val originName = schedule.firstOrNull()?.station?.name ?: "Jakarta Kota"
        val destName = schedule.lastOrNull()?.station?.name ?: "Bogor"

        return SimSnapshot(
            screen = screen,
            isPaused = isPaused,
            distanceMeters = distanceMeters,
            direction = routeDirection,
            speedMps = abs(velocityMps),
            speedKmh = speedKmh,
            accelerationMps2 = accelerationMps2,
            gradePercent = pose.grade * routeDirection * 100f,
            elevationMeters = pose.y,
            simTimeSeconds = simTimeSeconds,
            reverser = reverser,
            powerNotch = powerNotch,
            brakeNotch = brakeNotch,
            brakePressureBar = brakePressureBar,
            emergencyLocked = emergencyLocked,
            doorsOpen = doorsOpen,
            doorOpenProgress = doorOpenProgress,
            leftDoorsOpen = leftDoorsOpen,
            rightDoorsOpen = rightDoorsOpen,
            leftDoorOpenProgress = leftDoorOpenProgress,
            rightDoorOpenProgress = rightDoorOpenProgress,
            expectedDoorSide = expectedSide,
            doorInterlockActive = interlock,
            activeSfCount = activeSfCount,
            lastStopAccuracyMeters = lastStopAccuracyMeters,
            lastStopRating = lastStopRating,
            dwellRemainingSec = dwellRemainingSec,
            canSkipDwell = doorsOpen && dwellRemainingSec > 1.5f,
            waitingDepartureClearance = waitingDepartureClearance,
            currentStopOrder = nextStopIndex.coerceIn(1, max(1, schedule.size)),
            totalStops = max(1, schedule.size),
            currentStation = prevStop?.station,
            nextScheduledStop = nextStop,
            distanceToNextStopMeters = distToNextStop,
            scheduleDeltaSeconds = scheduleDelta,
            speedLimitKmh = limitKmh,
            upcomingSpeedLimitKmh = upcoming?.first,
            distanceToSpeedLimitMeters = upcoming?.second,
            nextSignalAspect = signalAspect,
            distanceToNextSignalMeters = distSignal,
            isOverspeed = isOverspeed,
            isWheelSlip = wheelSlipActive,
            vigilanceAlertActive = vigilanceAlertActive,
            vigilanceCountdownSec = vigilanceCountdownSec,
            hornActive = hornActive,
            statusPrompt = statusPrompt,
            guideHint = guideHint,
            cabLamps = lamps,
            cabSwayRollRad = cabSwayRollRad,
            cabPitchRad = cabPitchRad,
            wiperAngleRad = wiperAngleRad,
            cameraMode = cameraMode,
            weather = config.weather,
            railCondition = config.railCondition,
            trainSpec = config.trainSpec,
            trainNumber = config.trainNumber,
            routeTitle = "$originName → $destName",
            npcTrains = npcTrains.toList(),
            score = score,
            spadCount = spadCount,
            overspeedSeconds = overspeedSeconds,
            stopRecords = stopRecords.toList(),
            schedule = schedule,
            tripCompleted = tripCompleted,
            fps = measuredFps,
            audioCueCounter = audioCueCounter,
            lastAudioCue = lastAudioCue
        )
    }

    /**
     * Serializes active trip progress to JSON for Save/Load persistence (pure Kotlin, JVM-testable).
     */
    fun exportSaveJson(): String = synchronized(lock) {
        val entries = listOf(
            "\"startIdx\":${config.startStationIndex}",
            "\"endIdx\":${config.endStationIndex}",
            "\"startTime\":${config.startTimeSeconds}",
            "\"trainId\":\"${config.trainSpec.id}\"",
            "\"weather\":\"${config.weather.name}\"",
            "\"rail\":\"${config.railCondition.name}\"",
            "\"trainNumber\":\"${config.trainNumber.replace("\"", "")}\"",
            "\"distance\":$distanceMeters",
            "\"velocity\":$velocityMps",
            "\"simTime\":$simTimeSeconds",
            "\"nextStopIndex\":$nextStopIndex",
            "\"score\":$score",
            "\"spadCount\":$spadCount",
            "\"departedOrigin\":$departedOrigin"
        )
        "{${entries.joinToString(",")}}"
    }

    fun importSaveJson(jsonStr: String): Boolean = synchronized(lock) {
        return try {
            val map = parseFlatJson(jsonStr)
            val cfg = TripConfig(
                startStationIndex = map["startIdx"]!!.toInt(),
                endStationIndex = map["endIdx"]!!.toInt(),
                startTimeSeconds = map["startTime"]!!.toFloat(),
                trainSpec = TrainCatalog.byId(map["trainId"]!!),
                weather = WeatherType.valueOf(map["weather"]!!),
                railCondition = RailCondition.valueOf(map["rail"]!!),
                trainNumber = map["trainNumber"] ?: "KA 1320"
            )
            startTrip(cfg)
            distanceMeters = map["distance"]!!.toFloat()
            velocityMps = map["velocity"]!!.toFloat()
            simTimeSeconds = map["simTime"]!!.toFloat()
            nextStopIndex = map["nextStopIndex"]!!.toInt().coerceIn(1, schedule.lastIndex)
            score = map["score"]!!.toInt()
            spadCount = map["spadCount"]!!.toInt()
            departedOrigin = map["departedOrigin"]?.toBoolean() ?: true
            cachedSnapshot = buildSnapshotLocked()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun parseFlatJson(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val regex = Regex("\"([A-Za-z0-9_]+)\"\\s*:\\s*(?:\"([^\"]*)\"|([^,}\\s]+))")
        for (match in regex.findAll(raw)) {
            val key = match.groupValues[1]
            val value = if (match.groupValues[2].isNotEmpty() || match.value.contains(":\"\"")) {
                match.groupValues[2]
            } else {
                match.groupValues[3]
            }
            result[key] = value
        }
        return result
    }
}
