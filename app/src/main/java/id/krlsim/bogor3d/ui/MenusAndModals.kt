package id.krlsim.bogor3d.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.krlsim.bogor3d.model.GraphicsPreset
import id.krlsim.bogor3d.model.LeverStyle
import id.krlsim.bogor3d.model.RailCondition
import id.krlsim.bogor3d.model.SimSettings
import id.krlsim.bogor3d.model.SimSnapshot
import id.krlsim.bogor3d.model.TrainCatalog
import id.krlsim.bogor3d.model.TripConfig
import id.krlsim.bogor3d.model.WeatherType
import id.krlsim.bogor3d.simulation.BogorLineRoute
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MainMenuOverlay(
    hasSavedTrip: Boolean,
    onStartTrip: (TripConfig) -> Unit,
    onLoadSavedTrip: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit
) {
    var startIdx by remember { mutableIntStateOf(0) } // B01 Jakarta Kota
    var endIdx by remember { mutableIntStateOf(23) }  // B24 Bogor
    var selectedTimeIdx by remember { mutableIntStateOf(2) } // 16:53 Sore default!
    var selectedTrainIdx by remember { mutableIntStateOf(0) }
    var selectedWeather by remember { mutableStateOf(WeatherType.CERAH) }

    val timePresets = listOf(
        "07:15 Pagi" to 26_100f,
        "12:00 Siang" to 43_200f,
        "16:53 Sore" to 60_780f,
        "18:05 Senja" to 65_100f,
        "20:30 Malam" to 73_800f
    )

    val stations = BogorLineRoute.stations
    val startSt = stations[startIdx]
    val endSt = stations[endIdx]
    val routeKm = abs(endSt.distanceMeters - startSt.distanceMeters) / 1000f
    val stopCount = abs(endIdx - startIdx) + 1

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0xD608101D), Color(0x8808101D), Color(0xCC08101D))
                )
            )
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // LEFT COLUMN: Title & Trip Configurator
            Column(
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(SimColors.CommuterRed)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("LIN BOGOR", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Text("ANDROID NATIVE · OPENGL ES 3.0", color = SimColors.PowerCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "KRL SIM 3D",
                    color = SimColors.TextPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "Simulator KRL Jabodetabek · Jakarta Kota — Bogor",
                    color = SimColors.TextMuted,
                    fontSize = 12.sp
                )

                Spacer(Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SimColors.HudBgStrong,
                    border = BorderStroke(1.dp, SimColors.HudBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Station selector row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StationStepper(
                                label = "Berangkat",
                                value = "${startSt.code} ${startSt.name}",
                                onPrev = {
                                    val next = (startIdx - 1 + stations.size) % stations.size
                                    if (next != endIdx) startIdx = next
                                },
                                onNext = {
                                    val next = (startIdx + 1) % stations.size
                                    if (next != endIdx) startIdx = next
                                },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    val tmp = startIdx
                                    startIdx = endIdx
                                    endIdx = tmp
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = "Balik rute", tint = SimColors.PowerCyan)
                            }
                            StationStepper(
                                label = "Tujuan",
                                value = "${endSt.code} ${endSt.name}",
                                onPrev = {
                                    val next = (endIdx - 1 + stations.size) % stations.size
                                    if (next != startIdx) endIdx = next
                                },
                                onNext = {
                                    val next = (endIdx + 1) % stations.size
                                    if (next != startIdx) endIdx = next
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Train rolling stock chips
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TrainCatalog.ALL.forEachIndexed { idx, spec ->
                                ChoiceChip(
                                    label = "${spec.name.substringBefore(" (")} (${spec.carNumber})",
                                    selected = selectedTrainIdx == idx,
                                    accent = SimColors.CommuterRed,
                                    onClick = { selectedTrainIdx = idx }
                                )
                            }
                        }

                        // Time of day chips
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            timePresets.forEachIndexed { idx, (label, _) ->
                                ChoiceChip(
                                    label = label,
                                    selected = selectedTimeIdx == idx,
                                    accent = SimColors.BrakeAmber,
                                    onClick = { selectedTimeIdx = idx }
                                )
                            }
                        }

                        // Weather chips
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WeatherType.entries.forEach { w ->
                                ChoiceChip(
                                    label = w.label,
                                    selected = selectedWeather == w,
                                    accent = SimColors.PowerCyan,
                                    onClick = { selectedWeather = w }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val trainSpec = TrainCatalog.ALL[selectedTrainIdx]
                            val rail = if (selectedWeather == WeatherType.HUJAN) RailCondition.BASAH else RailCondition.KERING
                            onStartTrip(
                                TripConfig(
                                    startStationIndex = startIdx,
                                    endStationIndex = endIdx,
                                    startTimeSeconds = timePresets[selectedTimeIdx].second,
                                    trainSpec = trainSpec,
                                    weather = selectedWeather,
                                    railCondition = rail,
                                    trainNumber = if (endIdx > startIdx) "KA 1320" else "KA 1321"
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SimColors.CommuterRed),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(4.dp))
                        Text("Jadi Masinis", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }

                    if (hasSavedTrip) {
                        OutlinedButton(
                            onClick = onLoadSavedTrip,
                            border = BorderStroke(1.dp, SimColors.PowerCyan),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, tint = SimColors.PowerCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Lanjutkan", color = SimColors.PowerCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // RIGHT COLUMN: Quick info + Menu Shortcuts
            Column(
                modifier = Modifier
                    .weight(0.75f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.End
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SimColors.HudBgStrong,
                    border = BorderStroke(1.dp, SimColors.HudBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("RINGKASAN DINAS", color = SimColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${startSt.name} → ${endSt.name}",
                            color = SimColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format("%.2f km · %d Stasiun · Elevasi %.0f–%.0f m", routeKm, stopCount, startSt.elevationMeters, endSt.elevationMeters),
                            color = SimColors.BrakeAmber,
                            fontSize = 11.sp
                        )
                        HorizontalDivider(color = SimColors.HudBorder)
                        MenuTileButton(Icons.Default.Map, "Peta Jalur Lin Bogor", onOpenMap)
                        MenuTileButton(Icons.Default.Settings, "Pengaturan Simulator", onOpenSettings)
                        MenuTileButton(Icons.AutoMirrored.Filled.HelpOutline, "Panduan Masinis & Kontrol", onOpenHelp)
                    }
                }
            }
        }
    }
}

@Composable
private fun StationStepper(
    label: String,
    value: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(label, color = SimColors.TextMuted, fontSize = 10.sp)
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(SimColors.HudSurface)
                .border(1.dp, SimColors.HudBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "‹",
                color = SimColors.PowerCyan,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onPrev() }.padding(horizontal = 6.dp)
            )
            Text(
                text = value,
                color = SimColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Text(
                "›",
                color = SimColors.PowerCyan,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onNext() }.padding(horizontal = 6.dp)
            )
        }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable { onClick() },
        shape = RoundedCornerShape(8.dp),
        color = if (selected) accent.copy(alpha = 0.28f) else SimColors.HudSurface,
        border = BorderStroke(1.dp, if (selected) accent else SimColors.HudBorder)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else SimColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun MenuTileButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = SimColors.HudSurface,
        border = BorderStroke(1.dp, SimColors.HudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = SimColors.PowerCyan, modifier = Modifier.size(18.dp))
            Text(label, color = SimColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun PauseModal(
    saveMessage: String?,
    onResume: () -> Unit,
    onSave: () -> Unit,
    onRestartStop: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onExitToMenu: () -> Unit
) {
    ModalContainer(title = "Simulator Dijeda", onClose = onResume, widthFraction = 0.48f) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onResume,
                colors = ButtonDefaults.buttonColors(containerColor = SimColors.PowerCyan),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Lanjutkan Dinas", color = Color(0xFF04111F), fontWeight = FontWeight.ExtraBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSave, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Simpan", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onRestartStop, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ulang Stasiun", fontSize = 12.sp)
                }
            }
            if (!saveMessage.isNullOrBlank()) {
                Text(saveMessage, color = SimColors.SignalGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenMap, modifier = Modifier.weight(1f)) { Text("Peta Jalur", fontSize = 12.sp) }
                OutlinedButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) { Text("Pengaturan", fontSize = 12.sp) }
            }
            OutlinedButton(onClick = onOpenHelp, modifier = Modifier.fillMaxWidth()) { Text("Panduan Kontrol", fontSize = 12.sp) }
            Button(
                onClick = onExitToMenu,
                colors = ButtonDefaults.buttonColors(containerColor = SimColors.EmergencyRed.copy(alpha = 0.85f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Kembali ke Menu Utama", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun SettingsModal(
    settings: SimSettings,
    currentWeather: WeatherType,
    currentRail: RailCondition,
    onUpdateSettings: (SimSettings) -> Unit,
    onSetWeather: (WeatherType) -> Unit,
    onSetRail: (RailCondition) -> Unit,
    onClose: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    ModalContainer(title = "Pengaturan Simulator", onClose = onClose, widthFraction = 0.68f) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChoiceChip("Grafis & Kontrol", tab == 0, SimColors.PowerCyan) { tab = 0 }
            ChoiceChip("Audio KRL", tab == 1, SimColors.BrakeAmber) { tab = 1 }
            ChoiceChip("Cuaca & Rel", tab == 2, SimColors.SignalGreen) { tab = 2 }
        }
        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (tab) {
                0 -> {
                    Text("Kualitas Grafis 3D", color = SimColors.TextMuted, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GraphicsPreset.entries.forEach { p ->
                            ChoiceChip(p.label, settings.graphicsPreset == p, SimColors.PowerCyan) {
                                onUpdateSettings(settings.copy(graphicsPreset = p))
                            }
                        }
                    }
                    Text("Gaya Tuas Master Controller", color = SimColors.TextMuted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LeverStyle.entries.forEach { style ->
                            ChoiceChip(style.label, settings.leverStyle == style, SimColors.BrakeAmber) {
                                onUpdateSettings(settings.copy(leverStyle = style))
                            }
                        }
                    }
                    SettingToggle("Bayangan Matahari (Shadow Map)", settings.shadowsEnabled) { onUpdateSettings(settings.copy(shadowsEnabled = it)) }
                    SettingToggle("Refleksi Logam & Kaca (Fresnel)", settings.reflectionsEnabled) { onUpdateSettings(settings.copy(reflectionsEnabled = it)) }
                    SettingToggle("Tampilkan FPS", settings.showFps) { onUpdateSettings(settings.copy(showFps = it)) }
                    SettingToggle("Sistem Vigilance (Deadman)", settings.vigilanceEnabled) { onUpdateSettings(settings.copy(vigilanceEnabled = it)) }
                    SettingToggle("Guncangan & Miring Kabin", settings.trainSwayEnabled) { onUpdateSettings(settings.copy(trainSwayEnabled = it)) }
                    SettingToggle("Wiper Otomatis Saat Hujan", settings.wiperEnabled) { onUpdateSettings(settings.copy(wiperEnabled = it)) }
                }
                1 -> {
                    VolumeRow("Volume Utama", settings.masterVolume) { onUpdateSettings(settings.copy(masterVolume = it)) }
                    VolumeRow("Motor Traksi & Rel", settings.trainVolume) { onUpdateSettings(settings.copy(trainVolume = it)) }
                    VolumeRow("Klakson KRL", settings.hornVolume) { onUpdateSettings(settings.copy(hornVolume = it)) }
                    VolumeRow("Bel Stasiun & Hujan", settings.ambienceVolume) { onUpdateSettings(settings.copy(ambienceVolume = it)) }
                }
                2 -> {
                    Text("Cuaca Seketika", color = SimColors.TextMuted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeatherType.entries.forEach { w ->
                            ChoiceChip(w.label, currentWeather == w, SimColors.PowerCyan) { onSetWeather(w) }
                        }
                    }
                    Text("Kondisi Adhesi Rel", color = SimColors.TextMuted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RailCondition.entries.forEach { r ->
                            ChoiceChip(r.label, currentRail == r, SimColors.BrakeAmber) { onSetRail(r) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = SimColors.TextPrimary, fontSize = 12.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun VolumeRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = SimColors.TextPrimary, fontSize = 12.sp)
            Text("${(value * 100).roundToInt()}%", color = SimColors.PowerCyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            colors = SliderDefaults.colors(thumbColor = SimColors.PowerCyan, activeTrackColor = SimColors.PowerCyan)
        )
    }
}

@Composable
fun RouteMapModal(snapshot: SimSnapshot, onClose: () -> Unit) {
    val routePts = remember { id.krlsim.bogor3d.simulation.TrackSpline.fullRouteOverview(350f) }

    ModalContainer(title = "Peta Geografis & Elevasi Red Line (54.81 km)", onClose = onClose, widthFraction = 0.84f) {
        Row(
            modifier = Modifier.fillMaxWidth().height(255.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // LEFT: True North-Up Geographic GPS Map of Red Line (Jakarta Kota -> Bogor)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SimColors.HudSurface,
                border = BorderStroke(1.dp, SimColors.HudBorder),
                modifier = Modifier.weight(0.55f).fillMaxHeight()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        if (routePts.size >= 2) {
                            val minX = routePts.minOf { it.x }
                            val maxX = routePts.maxOf { it.x }
                            val minZ = routePts.minOf { it.z }
                            val maxZ = routePts.maxOf { it.z }
                            val spanX = (maxX - minX).coerceAtLeast(1000f)
                            val spanZ = (maxZ - minZ).coerceAtLeast(1000f)
                            val scale = minOf(size.width / spanX, size.height / spanZ) * 0.92f
                            val padX = (size.width - spanX * scale) * 0.5f
                            val padY = (size.height - spanZ * scale) * 0.5f

                            fun toScreen(wx: Float, wz: Float): Offset =
                                Offset(padX + (wx - minX) * scale, padY + (wz - minZ) * scale)

                            val path = Path()
                            routePts.forEachIndexed { idx, p ->
                                val o = toScreen(p.x, p.z)
                                if (idx == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                            }
                            drawPath(path, color = SimColors.CommuterRed, style = Stroke(width = 4.5f))

                            for (st in BogorLineRoute.stations) {
                                val sp = id.krlsim.bogor3d.simulation.TrackSpline.sample(st.distanceMeters)
                                val o = toScreen(sp.x, sp.z)
                                val r = if (st.isInterchange) 4.2f else 2.5f
                                drawCircle(Color.White, radius = r + 1.2f, center = o)
                                drawCircle(SimColors.CommuterRed, radius = r, center = o)
                            }

                            val trainPose = id.krlsim.bogor3d.simulation.TrackSpline.sample(snapshot.distanceMeters)
                            val trainPt = toScreen(trainPose.x, trainPose.z)
                            drawCircle(SimColors.PowerCyan.copy(alpha = 0.35f), radius = 11f, center = trainPt)
                            drawCircle(SimColors.PowerCyan, radius = 5.5f, center = trainPt)
                            drawCircle(Color.White, radius = 2.2f, center = trainPt)
                        }
                    }
                    Text(
                        "N ↑",
                        color = SimColors.BrakeAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                    )
                    Text(
                        "JAK KOTA",
                        color = SimColors.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    )
                    Text(
                        "BOGOR",
                        color = SimColors.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                    )
                }
            }

            // RIGHT: Elevation Profile + Station List with Real Architecture Badges
            Column(
                modifier = Modifier.weight(1.25f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SimColors.HudSurface,
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                        val maxD = BogorLineRoute.TOTAL_LENGTH_METERS
                        val maxE = 260f
                        val path = Path()
                        BogorLineRoute.stations.forEachIndexed { idx, st ->
                            val x = (st.distanceMeters / maxD) * size.width
                            val y = size.height - (st.elevationMeters / maxE) * size.height
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color = SimColors.CommuterRed, style = Stroke(width = 3f))
                        val tx = (snapshot.distanceMeters.coerceIn(0f, maxD) / maxD) * size.width
                        val ty = size.height - (snapshot.elevationMeters / maxE) * size.height
                        drawCircle(SimColors.PowerCyan, radius = 5f, center = Offset(tx, ty))
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(BogorLineRoute.stations) { st ->
                        val isNear = abs(st.distanceMeters - snapshot.distanceMeters) < 130f
                        val archTag = when (st.style) {
                            id.krlsim.bogor3d.model.StationStyle.JAKARTA_KOTA_TERMINUS -> "3 Kubah · 11 Jlr"
                            id.krlsim.bogor3d.model.StationStyle.ELEVATED_1992 -> "Layang '92"
                            id.krlsim.bogor3d.model.StationStyle.MANGGARAI_MEGA_HUB -> "Hub 2 Lt · 4 Jlr"
                            id.krlsim.bogor3d.model.StationStyle.CAWANG_OVERPASS -> "Tol + LRT"
                            id.krlsim.bogor3d.model.StationStyle.TANJUNG_BARAT_TOD -> "JORR + TOD"
                            id.krlsim.bogor3d.model.StationStyle.UI_CAMPUS_FOREST -> "Hutan UI"
                            id.krlsim.bogor3d.model.StationStyle.PONDOK_CINA_CONCOURSE -> "Konkor Atas"
                            id.krlsim.bogor3d.model.StationStyle.DEPOK_HUB_YARD -> "4 Jlr + Dipo"
                            id.krlsim.bogor3d.model.StationStyle.CITAYAM_JUNCTION -> "Cabang Nambo"
                            id.krlsim.bogor3d.model.StationStyle.BOGOR_COLONIAL_TERMINUS -> "Kolonial · 8 Jlr"
                            id.krlsim.bogor3d.model.StationStyle.MULTI_TRACK_ISLAND -> "Peron Pulau"
                            id.krlsim.bogor3d.model.StationStyle.AT_GRADE_JPO -> "JPO"
                            else -> "Peron Sisi"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isNear) SimColors.PowerCyan.copy(alpha = 0.22f) else SimColors.HudSurface)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(SimColors.CommuterRed)
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(st.code, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(st.name, color = SimColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Text(archTag, color = SimColors.PowerCyan, fontSize = 9.sp)
                            }
                            Text(
                                text = String.format("%.1f km · +%dm", st.distanceMeters / 1000f, st.elevationMeters.toInt()),
                                color = SimColors.TextMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TripInfoModal(snapshot: SimSnapshot, onClose: () -> Unit) {
    ModalContainer(title = "Jadwal & Evaluasi · ${snapshot.trainNumber} (${snapshot.trainSpec.carNumber})", onClose = onClose, widthFraction = 0.74f) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(snapshot.routeTitle, color = SimColors.PowerCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("Skor Dinas: ${snapshot.score}/100 · SPAD: ${snapshot.spadCount}", color = SimColors.BrakeAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.height(210.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(snapshot.schedule) { stop ->
                val rec = snapshot.stopRecords.firstOrNull { it.stationCode == stop.station.code }
                val isNext = snapshot.nextScheduledStop?.station?.code == stop.station.code
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isNext) SimColors.PowerCyan.copy(alpha = 0.18f) else SimColors.HudSurface)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${stop.station.code} ${stop.station.name}",
                        color = SimColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "${BogorLineRoute.formatClockShort(stop.arrivalTimeSec)} / ${BogorLineRoute.formatClockShort(stop.departureTimeSec)}",
                            color = SimColors.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (rec != null) {
                            Text(
                                "${rec.stopRating} (${String.format("%.1fm", rec.stopErrorMeters)})",
                                color = SimColors.SignalGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HelpModal(onClose: () -> Unit) {
    ModalContainer(title = "Panduan Masinis & Kontrol", onClose = onClose, widthFraction = 0.72f) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HelpLine("Tuas Power (P1–P5) & Rem (B1–B7/EB)", "Geser slider di kanan bawah atau ganti ke mode Tombol ± di Pengaturan.")
            HelpLine("Berhenti di Stasiun", "Hentikan kabin dalam jarak ±8 meter dari papan kuning 'S' agar pintu terbuka otomatis.")
            HelpLine("Rem Darurat (EB)", "Bila EB aktif (darurat / lewat sinyal merah / vigilance), tunggu kereta 0 km/h lalu tekan 'Lepas EB'.")
            HelpLine("Kamera & Gestur Layar", "Geser area 3D untuk melihat sekeliling kabin atau orbit luar. Cubit (pinch) untuk zoom. Ketuk 2x untuk reset arah pandang.")
            HelpLine("Keyboard Eksternal / Emulator", "W/X: Power/Rem · S: Netral · F/R: Maju/Mundur · H: Klakson · Q: Darurat · Space: Vigilance · T: Lewati Tunggu · 1/2/3: Kamera · M: Peta · V: HUD · Esc: Pause.")
        }
    }
}

@Composable
private fun HelpLine(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SimColors.HudSurface)
            .padding(8.dp)
    ) {
        Text(title, color = SimColors.PowerCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(body, color = SimColors.TextPrimary, fontSize = 11.sp)
    }
}

@Composable
fun TripSummaryOverlay(
    snapshot: SimSnapshot,
    onReturnMenu: () -> Unit
) {
    val grade = when {
        snapshot.score >= 95 -> "S"
        snapshot.score >= 85 -> "A"
        snapshot.score >= 72 -> "B"
        snapshot.score >= 55 -> "C"
        else -> "D"
    }
    ModalContainer(title = "Dinas Selesai · ${snapshot.routeTitle}", onClose = onReturnMenu, widthFraction = 0.66f) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Skor Akhir: ${snapshot.score} / 100", color = SimColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Stasiun Disinggahi: ${snapshot.stopRecords.size} · Pelanggaran SPAD: ${snapshot.spadCount} · Overspeed: ${snapshot.overspeedSeconds.roundToInt()} dtk",
                    color = SimColors.TextMuted,
                    fontSize = 11.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(SimColors.CommuterRed),
                contentAlignment = Alignment.Center
            ) {
                Text(grade, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onReturnMenu,
            colors = ButtonDefaults.buttonColors(containerColor = SimColors.PowerCyan),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Kembali ke Menu Utama", color = Color(0xFF04111F), fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun ModalContainer(
    title: String,
    onClose: () -> Unit,
    widthFraction: Float,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA040810))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            color = SimColors.HudBgStrong,
            border = BorderStroke(1.dp, SimColors.HudBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, color = SimColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = SimColors.TextMuted)
                    }
                }
                HorizontalDivider(color = SimColors.HudBorder, modifier = Modifier.padding(vertical = 6.dp))
                content()
            }
        }
    }
}
