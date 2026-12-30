package id.krlsim.bogor3d.storage

import android.content.Context
import id.krlsim.bogor3d.model.GraphicsPreset
import id.krlsim.bogor3d.model.LeverStyle
import id.krlsim.bogor3d.model.SimSettings

/**
 * Lightweight SharedPreferences persistence for saved trip progress and user simulator settings.
 */
class TripStorage(context: Context) {

    private val prefs = context.getSharedPreferences("krl_sim_3d_prefs", Context.MODE_PRIVATE)

    fun saveTrip(json: String) {
        prefs.edit().putString(KEY_SAVED_TRIP, json).apply()
    }

    fun loadSavedTrip(): String? = prefs.getString(KEY_SAVED_TRIP, null)

    fun hasSavedTrip(): Boolean = !prefs.getString(KEY_SAVED_TRIP, null).isNullOrBlank()

    fun saveSettings(s: SimSettings) {
        prefs.edit()
            .putString(KEY_GRAPHICS, s.graphicsPreset.name)
            .putBoolean(KEY_SHADOWS, s.shadowsEnabled)
            .putBoolean(KEY_REFLECTIONS, s.reflectionsEnabled)
            .putBoolean(KEY_FPS, s.showFps)
            .putString(KEY_LEVER, s.leverStyle.name)
            .putBoolean(KEY_VIGILANCE, s.vigilanceEnabled)
            .putBoolean(KEY_SWAY, s.trainSwayEnabled)
            .putBoolean(KEY_WIPER, s.wiperEnabled)
            .putFloat(KEY_VOL_MASTER, s.masterVolume)
            .putFloat(KEY_VOL_TRAIN, s.trainVolume)
            .putFloat(KEY_VOL_HORN, s.hornVolume)
            .putFloat(KEY_VOL_AMBIENCE, s.ambienceVolume)
            .apply()
    }

    fun loadSettings(): SimSettings {
        return SimSettings(
            graphicsPreset = runCatching {
                GraphicsPreset.valueOf(prefs.getString(KEY_GRAPHICS, GraphicsPreset.HIGH.name)!!)
            }.getOrDefault(GraphicsPreset.HIGH),
            shadowsEnabled = prefs.getBoolean(KEY_SHADOWS, true),
            reflectionsEnabled = prefs.getBoolean(KEY_REFLECTIONS, true),
            showFps = prefs.getBoolean(KEY_FPS, true),
            leverStyle = runCatching {
                LeverStyle.valueOf(prefs.getString(KEY_LEVER, LeverStyle.SLIDER.name)!!)
            }.getOrDefault(LeverStyle.SLIDER),
            vigilanceEnabled = prefs.getBoolean(KEY_VIGILANCE, true),
            trainSwayEnabled = prefs.getBoolean(KEY_SWAY, true),
            wiperEnabled = prefs.getBoolean(KEY_WIPER, true),
            masterVolume = prefs.getFloat(KEY_VOL_MASTER, 0.85f),
            trainVolume = prefs.getFloat(KEY_VOL_TRAIN, 0.80f),
            hornVolume = prefs.getFloat(KEY_VOL_HORN, 0.90f),
            ambienceVolume = prefs.getFloat(KEY_VOL_AMBIENCE, 0.70f)
        )
    }

    companion object {
        private const val KEY_SAVED_TRIP = "saved_trip_json"
        private const val KEY_GRAPHICS = "graphics_preset"
        private const val KEY_SHADOWS = "shadows_enabled"
        private const val KEY_REFLECTIONS = "reflections_enabled"
        private const val KEY_FPS = "show_fps"
        private const val KEY_LEVER = "lever_style"
        private const val KEY_VIGILANCE = "vigilance_enabled"
        private const val KEY_SWAY = "train_sway_enabled"
        private const val KEY_WIPER = "wiper_enabled"
        private const val KEY_VOL_MASTER = "vol_master"
        private const val KEY_VOL_TRAIN = "vol_train"
        private const val KEY_VOL_HORN = "vol_horn"
        private const val KEY_VOL_AMBIENCE = "vol_ambience"
    }
}
