package id.krlsim.bogor3d.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import id.krlsim.bogor3d.model.AppScreen
import id.krlsim.bogor3d.model.AudioCue
import id.krlsim.bogor3d.model.SimSnapshot
import id.krlsim.bogor3d.model.WeatherType
import id.krlsim.bogor3d.simulation.TrainSimulation
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hybrid native railway audio engine combining:
 * 1. Real recorded railway samples from `assets/audio/` (Public Domain & CC BY-SA Wikimedia Commons):
 *    - `motor_jr205.ogg`: real JR East 205 Series traction/running loop (pitch & volume follow speed/notch)
 *    - `emu_run.ogg`: real commuter EMU high-speed running loop (crossfades above ~15 km/h)
 *    - `emu_depart.ogg`: real EMU traction departure recording triggered from standstill
 *    - `horn_jp.wav`: real Japanese commuter train air horn (SoundPool, instant response)
 *    - `station_chime.ogg`: real announcement opening chime
 *    - `door_open_chime.ogg` / `door_close_chime.ogg` / `door_buzzer.ogg` / `door_e3.ogg`
 *    - Optional user-supplied recordings: `ann_approach_<code>.{ogg,mp3,wav}`,
 *      `ann_arrive_<code>.{ogg,mp3,wav}`, `ann_depart_<code>.{ogg,mp3,wav}`
 * 2. Real-time low-latency PCM AudioTrack layer:
 *    - Rhythmic 25 m double-bogie rail-joint "dug-dug" clack synced to exact track distance
 *    - Rolling wheel/ballast bed rumble, pneumatic air-brake hiss, tropical rain ambience
 *    - Vigilance & ATS cab alerts + MT61/DM106 low-frequency reinforcement / fallback synth
 * 3. Indonesian station & onboard announcer via Android TextToSpeech (`id-ID`)
 *    played right after `station_chime.ogg` when custom announcement audio is absent.
 */
class TrainAudioEngine(
    private val context: Context,
    private val simulation: TrainSimulation
) {

    companion object {
        private const val SAMPLE_RATE = 22_050
        private const val BUFFER_SAMPLES = 1024
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val AUDIO_DIR = "audio/"
        private const val CONTROL_INTERVAL_MS = 75L
    }

    @Volatile
    private var running = false
    @Volatile
    private var hasRealMotorLoop = false
    @Volatile
    private var hasRealHorn = false
    @Volatile
    private var ttsReady = false

    private var synthThread: Thread? = null
    private var realAudioThread: Thread? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var soundPool: SoundPool? = null
    private var hornSoundId = 0
    private var hornStreamId = 0
    private var stationChimeSoundId = 0
    private var doorOpenChimeId = 0
    private var doorCloseChimeId = 0
    private var doorBuzzerId = 0
    private var doorMechId = 0
    private var hornLoaded = false

    private var motorPlayer: MediaPlayer? = null
    private var runPlayer: MediaPlayer? = null
    private var departPlayer: MediaPlayer? = null
    private var announcePlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null

    private var availableAssetNames: Set<String> = emptySet()

    fun start() {
        if (running) return
        running = true
        availableAssetNames = try {
            context.assets.list("audio")?.toSet() ?: emptySet()
        } catch (_: Throwable) {
            emptySet()
        }

        initRealAudioAssets()
        initTts()

        synthThread = Thread(::synthLoop, "KrlAudioSynth").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
        realAudioThread = Thread(::realAudioControlLoop, "KrlRealAudio").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        synthThread?.join(400)
        realAudioThread?.join(400)
        synthThread = null
        realAudioThread = null
        releaseRealAudio()
    }

    private fun initRealAudioAssets() {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0 && sampleId == hornSoundId) {
                    hornLoaded = true
                }
            }
            hornSoundId = loadPoolAsset(pool, "horn_jp.wav")
            stationChimeSoundId = loadPoolAsset(pool, "station_chime.ogg")
            doorOpenChimeId = loadPoolAsset(pool, "door_open_chime.ogg")
            doorCloseChimeId = loadPoolAsset(pool, "door_close_chime.ogg")
            doorBuzzerId = loadPoolAsset(pool, "door_buzzer.ogg")
            doorMechId = loadPoolAsset(pool, "door_e3.ogg")
            hasRealHorn = hornSoundId != 0
            soundPool = pool
        } catch (_: Throwable) {
            hasRealHorn = false
        }

        motorPlayer = createLoopingAssetPlayer("motor_jr205.ogg")
        runPlayer = createLoopingAssetPlayer("emu_run.ogg")
        departPlayer = createOneShotAssetPlayer("emu_depart.ogg")
        hasRealMotorLoop = motorPlayer != null
    }

    private fun loadPoolAsset(pool: SoundPool, fileName: String): Int {
        if (!availableAssetNames.contains(fileName)) return 0
        return try {
            context.assets.openFd(AUDIO_DIR + fileName).use { afd ->
                pool.load(afd, 1)
            }
        } catch (_: Throwable) {
            0
        }
    }

    private fun createLoopingAssetPlayer(fileName: String): MediaPlayer? {
        if (!availableAssetNames.contains(fileName)) return null
        return try {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            context.assets.openFd(AUDIO_DIR + fileName).use { afd ->
                player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            player.isLooping = true
            player.prepare()
            player.setVolume(0f, 0f)
            player.start()
            player
        } catch (_: Throwable) {
            null
        }
    }

    private fun createOneShotAssetPlayer(fileName: String): MediaPlayer? {
        if (!availableAssetNames.contains(fileName)) return null
        return try {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            context.assets.openFd(AUDIO_DIR + fileName).use { afd ->
                player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            player.isLooping = false
            player.prepare()
            player
        } catch (_: Throwable) {
            null
        }
    }

    private fun initTts() {
        mainHandler.post {
            if (!running) return@post
            try {
                tts = TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val engine = tts ?: return@TextToSpeech
                        val result = engine.setLanguage(Locale("id", "ID"))
                        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                            engine.language = Locale.getDefault()
                        }
                        engine.setPitch(1.04f)
                        engine.setSpeechRate(0.94f)
                        engine.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        ttsReady = true
                    }
                }
            } catch (_: Throwable) {
                ttsReady = false
            }
        }
    }

    private fun releaseRealAudio() {
        try {
            if (hornStreamId != 0) soundPool?.stop(hornStreamId)
            soundPool?.release()
        } catch (_: Throwable) {
        }
        soundPool = null
        hornStreamId = 0
        hornLoaded = false
        hasRealHorn = false
        hasRealMotorLoop = false

        listOf(motorPlayer, runPlayer, departPlayer, announcePlayer).forEach { player ->
            try {
                player?.stop()
                player?.release()
            } catch (_: Throwable) {
            }
        }
        motorPlayer = null
        runPlayer = null
        departPlayer = null
        announcePlayer = null

        val ttsRef = tts
        tts = null
        ttsReady = false
        mainHandler.post {
            try {
                ttsRef?.stop()
                ttsRef?.shutdown()
            } catch (_: Throwable) {
            }
        }
    }

    private fun realAudioControlLoop() {
        var lastCueCount = -1
        var prevHornActive = false
        var prevSpeedKmh = 0f
        var departCooldownMs = 0L
        var lastApproachCode = ""
        var smoothMotorVol = 0f
        var smoothRunVol = 0f
        var smoothPitch = 0.85f

        while (running) {
            val snap = simulation.snapshot()
            val settings = simulation.getSettings()
            val isActive = snap.screen == AppScreen.DRIVING && !snap.isPaused
            val master = if (isActive) settings.masterVolume else 0f
            val trainVol = settings.trainVolume * master
            val hornVol = settings.hornVolume * master
            val ambVol = settings.ambienceVolume * master
            val speedKmh = snap.speedKmh
            val nowMs = System.currentTimeMillis()

            // 1. Dynamic pitch/volume for real JR East 205 traction motor & EMU running loops
            val tractionBoost = if (snap.powerNotch > 0) 0.14f + (snap.powerNotch / 5f) * 0.28f else 0f
            val regenBoost = if (snap.brakeNotch in 1..7 && speedKmh > 6f) 0.16f else 0f
            val targetMotorVol = if (!isActive) 0f else {
                val baseIdle = if (speedKmh < 1f) 0.16f else 0.24f
                val spdRamp = (speedKmh / 48f).coerceIn(0f, 1f) * 0.42f
                ((baseIdle + spdRamp + tractionBoost + regenBoost) * trainVol).coerceIn(0f, 0.92f)
            }
            val targetRunVol = if (!isActive) 0f else {
                val runFactor = ((speedKmh - 12f) / 68f).coerceIn(0f, 1f)
                (runFactor * 0.68f * trainVol).coerceIn(0f, 0.88f)
            }
            val targetPitch = (0.72f + (speedKmh / 95f) * 0.66f + snap.powerNotch * 0.025f).coerceIn(0.68f, 1.52f)

            smoothMotorVol += (targetMotorVol - smoothMotorVol) * 0.22f
            smoothRunVol += (targetRunVol - smoothRunVol) * 0.20f
            smoothPitch += (targetPitch - smoothPitch) * 0.18f

            motorPlayer?.let { mp ->
                try {
                    mp.setVolume(smoothMotorVol, smoothMotorVol)
                    if (isActive && !mp.isPlaying) mp.start()
                    if (smoothMotorVol > 0.01f) {
                        mp.playbackParams = PlaybackParams().setPitch(smoothPitch).setSpeed(smoothPitch.coerceIn(0.75f, 1.38f))
                    }
                } catch (_: Throwable) {
                }
            }
            runPlayer?.let { rp ->
                try {
                    rp.setVolume(smoothRunVol, smoothRunVol)
                    if (isActive && !rp.isPlaying) rp.start()
                    if (smoothRunVol > 0.02f) {
                        val runSpeed = (0.82f + (speedKmh / 100f) * 0.48f).coerceIn(0.78f, 1.36f)
                        rp.playbackParams = PlaybackParams().setPitch(runSpeed).setSpeed(runSpeed)
                    }
                } catch (_: Throwable) {
                }
            }

            // Trigger real EMU departure acceleration clip when pulling away from standstill
            if (isActive && snap.powerNotch > 0 && prevSpeedKmh < 1.8f && speedKmh >= 1.8f && nowMs > departCooldownMs) {
                departCooldownMs = nowMs + 14_000L
                departPlayer?.let { dp ->
                    try {
                        if (dp.isPlaying) dp.pause()
                        dp.seekTo(0)
                        val v = (0.48f * trainVol).coerceIn(0f, 0.85f)
                        dp.setVolume(v, v)
                        dp.start()
                    } catch (_: Throwable) {
                    }
                }
            }
            prevSpeedKmh = speedKmh

            // 2. Real horn playback via SoundPool
            val hornNow = isActive && snap.hornActive && hasRealHorn && hornLoaded
            if (hornNow && !prevHornActive) {
                hornStreamId = soundPool?.play(hornSoundId, hornVol, hornVol, 2, -1, 1.0f) ?: 0
            } else if (!hornNow && prevHornActive) {
                if (hornStreamId != 0) {
                    soundPool?.stop(hornStreamId)
                    hornStreamId = 0
                }
            } else if (hornNow && hornStreamId != 0) {
                soundPool?.setVolume(hornStreamId, hornVol, hornVol)
            }
            prevHornActive = hornNow

            // 3. Approaching station announcement (~140..320 m before next stop)
            val nextStation = snap.nextScheduledStop?.station
            if (isActive && nextStation != null &&
                snap.distanceToNextStopMeters in 140f..320f &&
                speedKmh > 6f &&
                lastApproachCode != nextStation.code
            ) {
                lastApproachCode = nextStation.code
                val destName = extractDestinationName(snap)
                val sidePhrase = when (snap.expectedDoorSide) {
                    id.krlsim.bogor3d.model.PlatformSide.LEFT -> "Pintu sebelah kiri akan dibuka."
                    id.krlsim.bogor3d.model.PlatformSide.RIGHT -> "Pintu sebelah kanan akan dibuka."
                    id.krlsim.bogor3d.model.PlatformSide.BOTH -> "Pintu sebelah kiri dan kanan akan dibuka."
                }
                playAnnouncement(
                    phase = "approach",
                    stationCode = nextStation.code,
                    text = "Perhatian. Sesaat lagi kita akan tiba di Stasiun ${nextStation.name}. $sidePhrase " +
                        "Periksa dan teliti kembali barang bawaan Anda, jangan sampai ada yang tertinggal. " +
                        "Kereta tujuan akhir $destName.",
                    volume = ambVol
                )
            }

            // 4. One-shot door, departure & station announcements
            if (snap.audioCueCounter != lastCueCount) {
                lastCueCount = snap.audioCueCounter
                if (isActive) {
                    when (snap.lastAudioCue) {
                        AudioCue.DOOR_OPEN -> {
                            playOneShotPool(doorOpenChimeId, ambVol * 0.85f)
                            playOneShotPool(doorMechId, trainVol * 0.65f, delayMs = 280L)
                            val st = snap.currentStation ?: nextStation
                            if (st != null) {
                                lastApproachCode = ""
                                val destName = extractDestinationName(snap)
                                val openSide = when {
                                    snap.leftDoorsOpen && snap.rightDoorsOpen -> "Pintu kiri dan kanan dibuka."
                                    snap.leftDoorsOpen -> "Pintu sebelah kiri dibuka."
                                    snap.rightDoorsOpen -> "Pintu sebelah kanan dibuka."
                                    else -> ""
                                }
                                playAnnouncement(
                                    phase = "arrive",
                                    stationCode = st.code,
                                    text = "Stasiun ${st.name}. $openSide Hati-hati melangkah, perhatikan celah antara peron dan kereta. " +
                                        "Tujuan akhir $destName.",
                                    volume = ambVol,
                                    initialDelayMs = 1150L
                                )
                            }
                        }
                        AudioCue.DOOR_CLOSE -> {
                            playOneShotPool(doorBuzzerId, ambVol * 0.72f)
                            playOneShotPool(doorCloseChimeId, ambVol * 0.80f, delayMs = 450L)
                            val destName = extractDestinationName(snap)
                            val stCode = (snap.currentStation ?: nextStation)?.code ?: "jakk"
                            playAnnouncement(
                                phase = "depart",
                                stationCode = stCode,
                                text = "Perhatian, pintu akan segera ditutup. Harap berhati-hati dan berdiri di belakang garis kuning. " +
                                    "Kereta tujuan $destName akan segera diberangkatkan.",
                                volume = ambVol,
                                initialDelayMs = 900L
                            )
                        }
                        AudioCue.DEPARTURE_BELL -> {
                            playOneShotPool(stationChimeSoundId, ambVol * 0.88f)
                        }
                        else -> Unit
                    }
                }
            }

            try {
                Thread.sleep(CONTROL_INTERVAL_MS)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun playOneShotPool(soundId: Int, volume: Float, delayMs: Long = 0L) {
        if (soundId == 0 || volume <= 0.01f) return
        val action = Runnable {
            try {
                soundPool?.play(soundId, volume.coerceIn(0f, 1f), volume.coerceIn(0f, 1f), 1, 0, 1.0f)
            } catch (_: Throwable) {
            }
        }
        if (delayMs > 0L) mainHandler.postDelayed(action, delayMs) else mainHandler.post(action)
    }

    private fun playAnnouncement(
        phase: String,
        stationCode: String,
        text: String,
        volume: Float,
        initialDelayMs: Long = 0L
    ) {
        if (volume <= 0.02f) return
        mainHandler.postDelayed({
            if (!running) return@postDelayed
            playOneShotPool(stationChimeSoundId, (volume * 0.78f).coerceIn(0f, 0.9f))

            val customFile = findCustomAnnouncementAsset(phase, stationCode.lowercase(Locale.ROOT))
            if (customFile != null) {
                mainHandler.postDelayed({
                    if (!running) return@postDelayed
                    playCustomAnnouncementFile(customFile, volume)
                }, 900L)
            } else if (ttsReady) {
                mainHandler.postDelayed({
                    if (!running) return@postDelayed
                    try {
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "krl_ann_${phase}_${stationCode}")
                    } catch (_: Throwable) {
                    }
                }, 950L)
            }
        }, initialDelayMs)
    }

    private fun findCustomAnnouncementAsset(phase: String, lowerCode: String): String? {
        val candidates = listOf(
            "ann_${phase}_${lowerCode}.ogg",
            "ann_${phase}_${lowerCode}.mp3",
            "ann_${phase}_${lowerCode}.wav"
        )
        return candidates.firstOrNull { availableAssetNames.contains(it) }
    }

    private fun playCustomAnnouncementFile(fileName: String, volume: Float) {
        try {
            announcePlayer?.stop()
            announcePlayer?.release()
        } catch (_: Throwable) {
        }
        announcePlayer = null
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            context.assets.openFd(AUDIO_DIR + fileName).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.prepare()
            val v = (volume * 0.95f).coerceIn(0f, 1f)
            mp.setVolume(v, v)
            mp.setOnCompletionListener { finished ->
                try {
                    finished.release()
                } catch (_: Throwable) {
                }
                if (announcePlayer === finished) announcePlayer = null
            }
            announcePlayer = mp
            mp.start()
        } catch (_: Throwable) {
        }
    }

    private fun extractDestinationName(snap: SimSnapshot): String {
        val arrowIdx = snap.routeTitle.indexOf("→")
        return if (arrowIdx >= 0 && arrowIdx + 1 < snap.routeTitle.length) {
            snap.routeTitle.substring(arrowIdx + 1).trim()
        } else {
            snap.schedule.lastOrNull()?.station?.name ?: "Bogor"
        }
    }

    private fun synthLoop() {
        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(BUFFER_SAMPLES * 2)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBufBytes * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Throwable) {
            return
        }

        val pcm = ShortArray(BUFFER_SAMPLES)
        var motorPhase1 = 0f
        var motorPhase2 = 0f
        var motorPhase3 = 0f
        var hornPhase1 = 0f
        var hornPhase2 = 0f
        var hornEnv = 0f
        var chimePhase = 0f
        var chimeTimer = 0f
        var chimeType = AudioCue.NONE
        var brakeHissEnv = 0f
        var lastCueCount = -1
        var lastJointBucket = 0
        var clackEnv = 0f
        var clackSecondDelay = 0f
        var lpNoise = 0f
        var bpNoise = 0f
        var vigBeepTimer = 0f

        try {
            track.play()
            val dtSample = 1f / SAMPLE_RATE

            while (running) {
                val snap = simulation.snapshot()
                val settings = simulation.getSettings()

                if (snap.audioCueCounter != lastCueCount) {
                    lastCueCount = snap.audioCueCounter
                    when (snap.lastAudioCue) {
                        AudioCue.BRAKE_APPLY -> brakeHissEnv = 0.72f
                        AudioCue.EMERGENCY_BRAKE -> brakeHissEnv = 1.0f
                        AudioCue.ATS_ALERT -> {
                            chimeType = AudioCue.ATS_ALERT
                            chimeTimer = 1.15f
                            chimePhase = 0f
                        }
                        AudioCue.VIGILANCE_BEEP -> {
                            chimeType = AudioCue.VIGILANCE_BEEP
                            chimeTimer = 0.55f
                        }
                        AudioCue.DOOR_OPEN, AudioCue.DOOR_CLOSE, AudioCue.DEPARTURE_BELL -> {
                            if (stationChimeSoundId == 0) {
                                chimeType = snap.lastAudioCue
                                chimeTimer = 1.15f
                                chimePhase = 0f
                            }
                        }
                        else -> Unit
                    }
                }

                val isActiveDrive = snap.screen == AppScreen.DRIVING && !snap.isPaused
                val masterGain = if (isActiveDrive) settings.masterVolume else settings.masterVolume * 0.12f
                val trainGain = settings.trainVolume
                val hornGain = settings.hornVolume
                val ambGain = settings.ambienceVolume

                // Rhythmic 25 m rail joint detection (double bogie "dug-dug")
                val jointBucket = (abs(snap.distanceMeters) / 25f).toInt()
                if (isActiveDrive && snap.speedMps > 1.8f && jointBucket != lastJointBucket) {
                    lastJointBucket = jointBucket
                    clackEnv = (0.42f + (snap.speedMps / 26f)).coerceAtMost(1.0f)
                    clackSecondDelay = (2.1f / snap.speedMps.coerceAtLeast(2f)).coerceIn(0.06f, 0.45f)
                }

                // Low-frequency MT61 DC motor roar + DM106 MG hum reinforcement (or full fallback)
                val speedKmh = snap.speedKmh
                val motorFreq = 68f + speedKmh * 3.15f + snap.powerNotch * 6f
                val synthWeight = if (hasRealMotorLoop) 0.24f else 1.0f
                val motorEffort = when {
                    !isActiveDrive -> 0f
                    snap.powerNotch > 0 -> (0.14f + (snap.powerNotch / 5f) * 0.22f) * synthWeight
                    snap.brakeNotch in 1..7 && speedKmh > 6f -> 0.12f * synthWeight
                    speedKmh > 1f -> 0.05f * (speedKmh / 60f).coerceAtMost(1f) * synthWeight
                    else -> 0.035f * synthWeight
                }

                val rollNoiseTarget = if (isActiveDrive) (speedKmh / 85f).coerceIn(0f, 1f) * 0.24f else 0f
                val rainNoiseTarget = if (snap.weather == WeatherType.HUJAN) 0.12f * ambGain else 0f
                val hornTarget = if (isActiveDrive && snap.hornActive && (!hasRealHorn || !hornLoaded)) 1f else 0f

                for (i in 0 until BUFFER_SAMPLES) {
                    var mix = 0f

                    // 1. MT61 DC motor / MG low-end bed (reinforces real JR 205 recording)
                    motorPhase1 = (motorPhase1 + TWO_PI * motorFreq * dtSample) % TWO_PI
                    motorPhase2 = (motorPhase2 + TWO_PI * (motorFreq * 1.98f) * dtSample) % TWO_PI
                    motorPhase3 = (motorPhase3 + TWO_PI * 102f * dtSample) % TWO_PI // DM106 MG idle hum
                    val motorSig = (sin(motorPhase1) * 0.56f + sin(motorPhase2) * 0.26f + sin(motorPhase3) * 0.18f) * motorEffort
                    mix += motorSig * trainGain

                    // 2. Rolling rail rumble, air-brake hiss & rain ambience
                    val white = Random.nextFloat() * 2f - 1f
                    lpNoise = lpNoise * 0.92f + white * 0.08f
                    bpNoise = bpNoise * 0.72f + white * 0.28f
                    mix += lpNoise * rollNoiseTarget * trainGain
                    mix += (white - lpNoise) * rainNoiseTarget

                    if (brakeHissEnv > 0.004f) {
                        mix += (bpNoise - lpNoise) * brakeHissEnv * 0.45f * trainGain
                        brakeHissEnv *= 0.99965f
                    }

                    // 3. Sharp double-bogie rail-joint "dug-dug" impulse
                    if (clackSecondDelay > 0f) {
                        clackSecondDelay -= dtSample
                        if (clackSecondDelay <= 0f) {
                            clackEnv = (clackEnv + 0.78f).coerceAtMost(1.0f)
                        }
                    }
                    if (clackEnv > 0.005f) {
                        mix += (lpNoise * 0.85f + bpNoise * 0.28f) * clackEnv * 0.92f * trainGain
                        clackEnv *= 0.9966f
                    }

                    // 4. Fallback dual-tone horn (only used if horn_jp.wav failed to load)
                    hornEnv += (hornTarget - hornEnv) * 0.006f
                    if (hornEnv > 0.003f) {
                        hornPhase1 = (hornPhase1 + TWO_PI * 311.1f * dtSample) % TWO_PI
                        hornPhase2 = (hornPhase2 + TWO_PI * 392.0f * dtSample) % TWO_PI
                        val h1 = sin(hornPhase1) + 0.42f * sin(hornPhase1 * 2f) + 0.22f * sin(hornPhase1 * 3f)
                        val h2 = sin(hornPhase2) + 0.38f * sin(hornPhase2 * 2f)
                        mix += (h1 * 0.55f + h2 * 0.45f) * 0.34f * hornEnv * hornGain
                    }

                    // 5. Cab alerts (ATS / vigilance) & fallback chimes
                    if (chimeTimer > 0f) {
                        chimeTimer -= dtSample
                        val freq = when (chimeType) {
                            AudioCue.DOOR_OPEN -> if (chimeTimer > 0.55f) 659.25f else 523.25f
                            AudioCue.DOOR_CLOSE -> if (chimeTimer > 0.55f) 587.33f else 440.0f
                            AudioCue.DEPARTURE_BELL -> if (((chimeTimer * 8f).toInt() % 2) == 0) 880f else 659.25f
                            AudioCue.ATS_ALERT -> if (((chimeTimer * 10f).toInt() % 2) == 0) 1180f else 0f
                            AudioCue.VIGILANCE_BEEP -> 1420f
                            else -> 0f
                        }
                        if (freq > 0f) {
                            chimePhase = (chimePhase + TWO_PI * freq * dtSample) % TWO_PI
                            val env = (chimeTimer / 1.15f).coerceIn(0f, 1f)
                            mix += sin(chimePhase) * 0.22f * env * ambGain
                        }
                    }

                    if (isActiveDrive && snap.vigilanceAlertActive) {
                        vigBeepTimer = (vigBeepTimer + dtSample) % 0.65f
                        if (vigBeepTimer < 0.18f) {
                            chimePhase = (chimePhase + TWO_PI * 1380f * dtSample) % TWO_PI
                            mix += sin(chimePhase) * 0.20f * ambGain
                        }
                    }

                    val out = (mix * masterGain).coerceIn(-0.95f, 0.95f)
                    pcm[i] = (out * Short.MAX_VALUE).toInt().toShort()
                }

                track.write(pcm, 0, BUFFER_SAMPLES)
            }
        } catch (_: Throwable) {
        } finally {
            try {
                track.stop()
                track.release()
            } catch (_: Throwable) {
            }
        }
    }
}
