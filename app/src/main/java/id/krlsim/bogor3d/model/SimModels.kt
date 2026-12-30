package id.krlsim.bogor3d.model

enum class WeatherType(val label: String) {
    CERAH("Cerah"),
    KABUT("Kabut"),
    HUJAN("Hujan")
}

enum class RailCondition(val label: String, val adhesionMultiplier: Float) {
    KERING("Kering", 1.0f),
    BASAH("Basah", 0.78f),
    LICIN("Licin", 0.58f)
}

enum class CameraMode(val label: String) {
    CAB("Kabin"),
    EXTERIOR("Luar"),
    FREECAM("Freecam")
}

enum class LeverStyle(val label: String) {
    SLIDER("Geser"),
    STEP_BUTTONS("Tombol ±")
}

enum class Reverser(val code: String, val label: String) {
    FORWARD("F", "Maju"),
    REVERSE("R", "Mundur")
}

enum class SignalAspect(val label: String) {
    GREEN("Hijau"),
    YELLOW("Kuning"),
    RED("Merah")
}

enum class AppScreen {
    MENU,
    DRIVING,
    SUMMARY
}

enum class GraphicsPreset(
    val label: String,
    val drawDistanceMeters: Float,
    val detailDensity: Int,
    val shadowMapSize: Int
) {
    LITE("Lite", 650f, 1, 0),
    BALANCED("Seimbang", 950f, 2, 1024),
    HIGH("Tinggi", 1300f, 3, 1536),
    ULTRA("Ultra", 1600f, 4, 2048)
}

enum class PlatformSide {
    LEFT,
    RIGHT,
    BOTH
}

enum class StationStyle {
    JAKARTA_KOTA_TERMINUS,
    ELEVATED_1992,
    GAMBIR_JOGLO,
    MANGGARAI_MEGA_HUB,
    AT_GRADE_SIDE_MODERN,
    CAWANG_OVERPASS,
    AT_GRADE_JPO,
    TANJUNG_BARAT_TOD,
    UI_CAMPUS_FOREST,
    PONDOK_CINA_CONCOURSE,
    MULTI_TRACK_ISLAND,
    DEPOK_HUB_YARD,
    CITAYAM_JUNCTION,
    BOGOR_COLONIAL_TERMINUS
}

data class Station(
    val index: Int,
    val code: String,
    val name: String,
    val distanceMeters: Float,
    val elevationMeters: Float,
    val isElevated: Boolean,
    val isInterchange: Boolean = false,
    val platformSide: PlatformSide = PlatformSide.BOTH,
    val dwellSeconds: Float = 25f,
    val isPassThrough: Boolean = false,
    val latitude: Double = -6.13761,
    val longitude: Double = 106.81319,
    val style: StationStyle = StationStyle.AT_GRADE_SIDE_MODERN,
    val trackCount: Int = 2,
    val accentRgb: FloatArray = floatArrayOf(0.84f, 0.14f, 0.18f)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Station) return false
        return index == other.index && code == other.code
    }

    override fun hashCode(): Int = 31 * index + code.hashCode()
}

data class SpeedZone(
    val startMeters: Float,
    val endMeters: Float,
    val limitKmh: Int
)

data class BlockSignal(
    val id: Int,
    val distanceMeters: Float,
    val isStationStarter: Boolean = false
)

data class LevelCrossing(
    val name: String,
    val distanceMeters: Float
)

data class TrainSpec(
    val id: String,
    val name: String,
    val carNumber: String,
    val liveryName: String,
    val carCount: Int,
    val carLengthMeters: Float,
    val massTons: Float,
    val maxTractiveEffortKn: Float,
    val maxPowerKw: Float,
    val maxServiceBrakeMps2: Float,
    val emergencyBrakeMps2: Float,
    val maxSpeedKmh: Float,
    val vvvfBaseFreqHz: Float,
    val frontPrimaryRgb: FloatArray,
    val frontAccentRgb: FloatArray,
    val bodySilverRgb: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TrainSpec) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

data class SimSettings(
    val graphicsPreset: GraphicsPreset = GraphicsPreset.HIGH,
    val shadowsEnabled: Boolean = true,
    val reflectionsEnabled: Boolean = true,
    val showFps: Boolean = true,
    val leverStyle: LeverStyle = LeverStyle.SLIDER,
    val vigilanceEnabled: Boolean = true,
    val trainSwayEnabled: Boolean = true,
    val wiperEnabled: Boolean = true,
    val masterVolume: Float = 0.85f,
    val trainVolume: Float = 0.80f,
    val hornVolume: Float = 0.90f,
    val ambienceVolume: Float = 0.70f
)

data class TripConfig(
    val startStationIndex: Int = 0,
    val endStationIndex: Int = 23,
    val startTimeSeconds: Float = 60780f, // 16:53:00
    val trainSpec: TrainSpec = TrainCatalog.JR_205,
    val weather: WeatherType = WeatherType.CERAH,
    val railCondition: RailCondition = RailCondition.KERING,
    val trainNumber: String = "KA 1320"
)

data class ScheduledStop(
    val station: Station,
    val arrivalTimeSec: Float,
    val departureTimeSec: Float
)

data class StopRecord(
    val stationCode: String,
    val stationName: String,
    val stopErrorMeters: Float,
    val scheduleDeltaSeconds: Float,
    val stopRating: String,
    val pointsAwarded: Int
)

data class NpcTrainState(
    val id: Int,
    val distanceMeters: Float,
    val speedMps: Float,
    val direction: Int, // +1 toward Bogor, -1 toward Jakarta Kota
    val carCount: Int,
    val trainSpec: TrainSpec
)

data class CabLamps(
    val pintu: Boolean = false,
    val daya: Boolean = false,
    val traksi: Boolean = false,
    val rem: Boolean = false,
    val darurat: Boolean = false,
    val ats: Boolean = false,
    val slip: Boolean = false,
    val vigilance: Boolean = false
)

data class SimSnapshot(
    val screen: AppScreen = AppScreen.MENU,
    val isPaused: Boolean = false,
    val distanceMeters: Float = 0f,
    val direction: Int = 1,
    val speedMps: Float = 0f,
    val speedKmh: Float = 0f,
    val accelerationMps2: Float = 0f,
    val gradePercent: Float = 0f,
    val elevationMeters: Float = 6f,
    val simTimeSeconds: Float = 60780f,
    val reverser: Reverser = Reverser.FORWARD,
    val powerNotch: Int = 0, // 0..5
    val brakeNotch: Int = 0, // 0..8 (8 = EB)
    val brakePressureBar: Float = 0f, // 0..5.0 bar
    val emergencyLocked: Boolean = false,
    val doorsOpen: Boolean = true,
    val doorOpenProgress: Float = 1f, // 0 closed .. 1 open (max of left/right)
    val leftDoorsOpen: Boolean = true,
    val rightDoorsOpen: Boolean = true,
    val leftDoorOpenProgress: Float = 1f,
    val rightDoorOpenProgress: Float = 1f,
    val expectedDoorSide: PlatformSide = PlatformSide.BOTH,
    val doorInterlockActive: Boolean = true,
    val activeSfCount: Int = 8,
    val lastStopAccuracyMeters: Float? = null,
    val lastStopRating: String = "",
    val dwellRemainingSec: Float = 0f,
    val canSkipDwell: Boolean = false,
    val waitingDepartureClearance: Boolean = false,
    val currentStopOrder: Int = 1,
    val totalStops: Int = 24,
    val currentStation: Station? = null,
    val nextScheduledStop: ScheduledStop? = null,
    val distanceToNextStopMeters: Float = 0f,
    val scheduleDeltaSeconds: Float = 0f,
    val speedLimitKmh: Int = 40,
    val upcomingSpeedLimitKmh: Int? = null,
    val distanceToSpeedLimitMeters: Float? = null,
    val nextSignalAspect: SignalAspect = SignalAspect.GREEN,
    val distanceToNextSignalMeters: Float = 120f,
    val isOverspeed: Boolean = false,
    val isWheelSlip: Boolean = false,
    val vigilanceAlertActive: Boolean = false,
    val vigilanceCountdownSec: Float = 7f,
    val hornActive: Boolean = false,
    val statusPrompt: String = "Izin berangkat",
    val guideHint: String = "Geser tuas Power ke atas (P1–P5) untuk berangkat.",
    val cabLamps: CabLamps = CabLamps(),
    val cabSwayRollRad: Float = 0f,
    val cabPitchRad: Float = 0f,
    val wiperAngleRad: Float = 0f,
    val cameraMode: CameraMode = CameraMode.CAB,
    val weather: WeatherType = WeatherType.CERAH,
    val railCondition: RailCondition = RailCondition.KERING,
    val trainSpec: TrainSpec = TrainCatalog.JR_205,
    val trainNumber: String = "KA 1320",
    val routeTitle: String = "Jakarta Kota → Bogor",
    val npcTrains: List<NpcTrainState> = emptyList(),
    val score: Int = 100,
    val spadCount: Int = 0,
    val overspeedSeconds: Float = 0f,
    val stopRecords: List<StopRecord> = emptyList(),
    val schedule: List<ScheduledStop> = emptyList(),
    val tripCompleted: Boolean = false,
    val fps: Int = 60,
    val audioCueCounter: Int = 0,
    val lastAudioCue: AudioCue = AudioCue.NONE
)

enum class AudioCue {
    NONE,
    DOOR_OPEN,
    DOOR_CLOSE,
    DEPARTURE_BELL,
    BRAKE_APPLY,
    EMERGENCY_BRAKE,
    VIGILANCE_BEEP,
    ATS_ALERT
}

object TrainCatalog {
    val JR_205 = TrainSpec(
        id = "jr205",
        name = "JR 205 Series (8 SF)",
        carNumber = "205-46",
        liveryName = "Commuter Merah-Kuning",
        carCount = 8,
        carLengthMeters = 20.0f,
        massTons = 264f,
        maxTractiveEffortKn = 215f,
        maxPowerKw = 2600f,
        maxServiceBrakeMps2 = 1.05f,
        emergencyBrakeMps2 = 1.48f,
        maxSpeedKmh = 100f,
        vvvfBaseFreqHz = 115f,
        frontPrimaryRgb = floatArrayOf(0.60f, 0.08f, 0.13f), // Deep KAI Commuter crimson-maroon
        frontAccentRgb = floatArrayOf(0.98f, 0.76f, 0.08f),  // Golden-yellow Commuter Line pinstripe
        bodySilverRgb = floatArrayOf(0.73f, 0.74f, 0.76f)    // Brushed stainless steel body
    )

    val TM_6000 = TrainSpec(
        id = "tm6000",
        name = "Tokyo Metro 6000 (8 SF)",
        carNumber = "6118",
        liveryName = "Commuter Merah-Putih",
        carCount = 8,
        carLengthMeters = 20.0f,
        massTons = 252f,
        maxTractiveEffortKn = 230f,
        maxPowerKw = 2850f,
        maxServiceBrakeMps2 = 1.12f,
        emergencyBrakeMps2 = 1.55f,
        maxSpeedKmh = 105f,
        vvvfBaseFreqHz = 148f,
        frontPrimaryRgb = floatArrayOf(0.80f, 0.11f, 0.16f),
        frontAccentRgb = floatArrayOf(0.96f, 0.86f, 0.22f),
        bodySilverRgb = floatArrayOf(0.82f, 0.84f, 0.87f)
    )

    val CLI_125 = TrainSpec(
        id = "cli125",
        name = "CLI-125 Commuter (8 SF)",
        carNumber = "125-04",
        liveryName = "Merah-Putih Modern",
        carCount = 8,
        carLengthMeters = 20.0f,
        massTons = 258f,
        maxTractiveEffortKn = 240f,
        maxPowerKw = 3000f,
        maxServiceBrakeMps2 = 1.15f,
        emergencyBrakeMps2 = 1.58f,
        maxSpeedKmh = 110f,
        vvvfBaseFreqHz = 162f,
        frontPrimaryRgb = floatArrayOf(0.76f, 0.12f, 0.18f),
        frontAccentRgb = floatArrayOf(0.96f, 0.96f, 0.97f),
        bodySilverRgb = floatArrayOf(0.86f, 0.87f, 0.89f)
    )

    val ALL = listOf(JR_205, TM_6000, CLI_125)

    fun byId(id: String): TrainSpec = ALL.firstOrNull { it.id == id } ?: JR_205
}
