package id.krlsim.bogor3d.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SimColors {
    val HudBg = Color(0xCC0D1726)
    val HudBgStrong = Color(0xE80A1220)
    val HudSurface = Color(0xFF152236)
    val HudBorder = Color(0x4D94A3B8)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFF94A3B8)
    val PowerCyan = Color(0xFF38BDF8)
    val BrakeAmber = Color(0xFFF59E0B)
    val EmergencyRed = Color(0xFFEF4444)
    val SignalGreen = Color(0xFF22C55E)
    val SignalYellow = Color(0xFFFACC15)
    val CommuterRed = Color(0xFFD6222A)
}

private val KrlDarkScheme = darkColorScheme(
    primary = SimColors.PowerCyan,
    secondary = SimColors.BrakeAmber,
    error = SimColors.EmergencyRed,
    background = Color(0xFF0A1220),
    surface = Color(0xFF111C2E),
    onPrimary = Color(0xFF04111F),
    onSecondary = Color(0xFF1F1302),
    onBackground = SimColors.TextPrimary,
    onSurface = SimColors.TextPrimary
)

@Composable
fun KrlSimTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KrlDarkScheme,
        content = content
    )
}
