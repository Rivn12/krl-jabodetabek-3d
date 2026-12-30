package id.krlsim.bogor3d

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import id.krlsim.bogor3d.audio.TrainAudioEngine
import id.krlsim.bogor3d.gl.KrlGlRenderer
import id.krlsim.bogor3d.gl.KrlSurfaceView
import id.krlsim.bogor3d.model.AppScreen
import id.krlsim.bogor3d.model.CameraMode
import id.krlsim.bogor3d.model.Reverser
import id.krlsim.bogor3d.model.SimSettings
import id.krlsim.bogor3d.model.SimSnapshot
import id.krlsim.bogor3d.simulation.TrainSimulation
import id.krlsim.bogor3d.storage.TripStorage
import id.krlsim.bogor3d.ui.DriverHudOverlay
import id.krlsim.bogor3d.ui.HelpModal
import id.krlsim.bogor3d.ui.KrlSimTheme
import id.krlsim.bogor3d.ui.MainMenuOverlay
import id.krlsim.bogor3d.ui.PauseModal
import id.krlsim.bogor3d.ui.RouteMapModal
import id.krlsim.bogor3d.ui.SettingsModal
import id.krlsim.bogor3d.ui.TripInfoModal
import id.krlsim.bogor3d.ui.TripSummaryOverlay

class MainActivity : ComponentActivity() {

    private lateinit var simulation: TrainSimulation
    private lateinit var storage: TripStorage
    private lateinit var audioEngine: TrainAudioEngine
    private var glSurfaceView: KrlSurfaceView? = null
    private var glRenderer: KrlGlRenderer? = null

    private var uiSnapshot by mutableStateOf(SimSnapshot())
    private var uiSettings by mutableStateOf(SimSettings())
    private var hasSavedTrip by mutableStateOf(false)
    private var hudVisible by mutableStateOf(true)
    private var showMapModal by mutableStateOf(false)
    private var showSettingsModal by mutableStateOf(false)
    private var showTripInfoModal by mutableStateOf(false)
    private var showHelpModal by mutableStateOf(false)
    private var saveToastMessage by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableImmersiveMode()

        storage = TripStorage(this)
        simulation = TrainSimulation()
        val loadedSettings = storage.loadSettings()
        simulation.updateSettings(loadedSettings)
        uiSettings = loadedSettings
        hasSavedTrip = storage.hasSavedTrip()
        uiSnapshot = simulation.snapshot()

        audioEngine = TrainAudioEngine(this, simulation)

        setContent {
            KrlSimTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Fullscreen hardware-accelerated OpenGL ES 3.0 3D scene
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val renderer = KrlGlRenderer(simulation, assetManager = ctx.assets) { latest ->
                                runOnUiThread {
                                    uiSnapshot = latest
                                }
                            }
                            glRenderer = renderer
                            KrlSurfaceView(
                                context = ctx,
                                simulation = simulation,
                                renderer = renderer,
                                onDoubleTap = {
                                    runOnUiThread {
                                        if (!hudVisible) hudVisible = true
                                    }
                                }
                            ).also { glSurfaceView = it }
                        }
                    )

                    // Screen-specific Jetpack Compose overlays
                    when (uiSnapshot.screen) {
                        AppScreen.MENU -> {
                            MainMenuOverlay(
                                hasSavedTrip = hasSavedTrip,
                                onStartTrip = { cfg ->
                                    saveToastMessage = null
                                    glRenderer?.resetCameraLook()
                                    simulation.startTrip(cfg)
                                    uiSnapshot = simulation.snapshot()
                                },
                                onLoadSavedTrip = {
                                    val raw = storage.loadSavedTrip()
                                    if (!raw.isNullOrBlank() && simulation.importSaveJson(raw)) {
                                        glRenderer?.resetCameraLook()
                                        uiSnapshot = simulation.snapshot()
                                    }
                                },
                                onOpenMap = { showMapModal = true },
                                onOpenSettings = { showSettingsModal = true },
                                onOpenHelp = { showHelpModal = true }
                            )
                        }

                        AppScreen.DRIVING -> {
                            DriverHudOverlay(
                                snapshot = uiSnapshot,
                                settings = uiSettings,
                                hudVisible = hudVisible,
                                onToggleHud = { hudVisible = !hudVisible },
                                onPause = {
                                    saveToastMessage = null
                                    simulation.setPaused(true)
                                    uiSnapshot = simulation.snapshot()
                                },
                                onOpenMap = { showMapModal = true },
                                onOpenTripInfo = { showTripInfoModal = true },
                                onSetPower = { simulation.setPowerNotch(it) },
                                onSetBrake = { simulation.setBrakeNotch(it) },
                                onSetNeutral = { simulation.setNeutral() },
                                onEmergencyBrake = { simulation.triggerEmergencyBrake() },
                                onSetReverser = { simulation.setReverser(it) },
                                onHornChange = { simulation.setHorn(it) },
                                onVigilanceAck = { simulation.acknowledgeVigilance() },
                                onSetCamera = {
                                    simulation.setCameraMode(it)
                                    glRenderer?.resetCameraLook()
                                },
                                onToggleLeftDoors = { simulation.toggleLeftDoors() },
                                onToggleRightDoors = { simulation.toggleRightDoors() },
                                onSkipDwell = { simulation.skipDwellTime() }
                            )

                            if (uiSnapshot.isPaused && !showMapModal && !showSettingsModal && !showHelpModal && !showTripInfoModal) {
                                PauseModal(
                                    saveMessage = saveToastMessage,
                                    onResume = {
                                        simulation.setPaused(false)
                                        uiSnapshot = simulation.snapshot()
                                    },
                                    onSave = {
                                        storage.saveTrip(simulation.exportSaveJson())
                                        hasSavedTrip = true
                                        saveToastMessage = "Perjalanan berhasil disimpan."
                                    },
                                    onRestartStop = {
                                        simulation.restartFromCurrentStop()
                                        uiSnapshot = simulation.snapshot()
                                    },
                                    onOpenMap = { showMapModal = true },
                                    onOpenSettings = { showSettingsModal = true },
                                    onOpenHelp = { showHelpModal = true },
                                    onExitToMenu = {
                                        simulation.returnToMenu()
                                        uiSnapshot = simulation.snapshot()
                                    }
                                )
                            }
                        }

                        AppScreen.SUMMARY -> {
                            TripSummaryOverlay(
                                snapshot = uiSnapshot,
                                onReturnMenu = {
                                    simulation.returnToMenu()
                                    uiSnapshot = simulation.snapshot()
                                }
                            )
                        }
                    }

                    // Global dialogs
                    if (showMapModal) {
                        RouteMapModal(snapshot = uiSnapshot, onClose = { showMapModal = false })
                    }
                    if (showTripInfoModal) {
                        TripInfoModal(snapshot = uiSnapshot, onClose = { showTripInfoModal = false })
                    }
                    if (showSettingsModal) {
                        SettingsModal(
                            settings = uiSettings,
                            currentWeather = uiSnapshot.weather,
                            currentRail = uiSnapshot.railCondition,
                            onUpdateSettings = { updated ->
                                uiSettings = updated
                                simulation.updateSettings(updated)
                                storage.saveSettings(updated)
                            },
                            onSetWeather = { simulation.setWeather(it) },
                            onSetRail = { simulation.setRailCondition(it) },
                            onClose = { showSettingsModal = false }
                        )
                    }
                    if (showHelpModal) {
                        HelpModal(onClose = { showHelpModal = false })
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveMode()
        glSurfaceView?.onResume()
        audioEngine.start()
    }

    override fun onPause() {
        audioEngine.stop()
        glSurfaceView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        audioEngine.stop()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (uiSnapshot.screen != AppScreen.DRIVING) {
            return super.onKeyDown(keyCode, event)
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_W -> { simulation.stepUpControl(); true }
            KeyEvent.KEYCODE_X -> { simulation.stepDownControl(); true }
            KeyEvent.KEYCODE_S -> { simulation.setNeutral(); true }
            KeyEvent.KEYCODE_F -> { simulation.setReverser(Reverser.FORWARD); true }
            KeyEvent.KEYCODE_R -> { simulation.setReverser(Reverser.REVERSE); true }
            KeyEvent.KEYCODE_Q -> { simulation.triggerEmergencyBrake(); true }
            KeyEvent.KEYCODE_H -> { simulation.setHorn(true); true }
            KeyEvent.KEYCODE_SPACE -> { simulation.acknowledgeVigilance(); true }
            KeyEvent.KEYCODE_T -> { simulation.skipDwellTime(); true }
            KeyEvent.KEYCODE_1 -> { simulation.setCameraMode(CameraMode.CAB); glRenderer?.resetCameraLook(); true }
            KeyEvent.KEYCODE_2 -> { simulation.setCameraMode(CameraMode.EXTERIOR); glRenderer?.resetCameraLook(); true }
            KeyEvent.KEYCODE_3 -> { simulation.setCameraMode(CameraMode.FREECAM); glRenderer?.resetCameraLook(); true }
            KeyEvent.KEYCODE_M -> { showMapModal = !showMapModal; true }
            KeyEvent.KEYCODE_V -> { hudVisible = !hudVisible; true }
            KeyEvent.KEYCODE_ESCAPE -> {
                simulation.setPaused(!uiSnapshot.isPaused)
                uiSnapshot = simulation.snapshot()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_H) {
            simulation.setHorn(false)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun enableImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
