package id.krlsim.bogor3d.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.krlsim.bogor3d.model.CameraMode
import id.krlsim.bogor3d.model.LeverStyle
import id.krlsim.bogor3d.model.PlatformSide
import id.krlsim.bogor3d.model.Reverser
import id.krlsim.bogor3d.model.SignalAspect
import id.krlsim.bogor3d.model.SimSettings
import id.krlsim.bogor3d.model.SimSnapshot
import id.krlsim.bogor3d.simulation.BogorLineRoute
import id.krlsim.bogor3d.simulation.TrackSpline
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DriverHudOverlay(
    snapshot: SimSnapshot,
    settings: SimSettings,
    hudVisible: Boolean,
    onToggleHud: () -> Unit,
    onPause: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenTripInfo: () -> Unit,
    onSetPower: (Int) -> Unit,
    onSetBrake: (Int) -> Unit,
    onSetNeutral: () -> Unit,
    onEmergencyBrake: () -> Unit,
    onSetReverser: (Reverser) -> Unit,
    onHornChange: (Boolean) -> Unit,
    onVigilanceAck: () -> Unit,
    onSetCamera: (CameraMode) -> Unit,
    onToggleLeftDoors: () -> Unit,
    onToggleRightDoors: () -> Unit,
    onSkipDwell: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (!hudVisible) {
            // Minimal restore button when HUD is hidden
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clickable { onToggleHud() },
                shape = RoundedCornerShape(10.dp),
                color = SimColors.HudBg,
                border = BorderStroke(1.dp, SimColors.HudBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = "Tampilkan HUD", tint = SimColors.TextPrimary, modifier = Modifier.size(16.dp))
                    Text("HUD", color = SimColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            return
        }

        // 1. TOP-LEFT TELEMETRY CLUSTER
        Column(
            modifier = Modifier.align(Alignment.TopStart),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PrimaryTelemetryPill(snapshot)
            SecondaryTelemetryPill(snapshot)
            TimetablePill(snapshot)
            if (snapshot.distanceToNextStopMeters in -18f..180f || snapshot.doorsOpen) {
                SfAlignmentPill(snapshot)
            }
            if (snapshot.guideHint.isNotBlank()) {
                GuideHintPill(snapshot.guideHint)
            }
        }

        // 2. TOP-RIGHT PAUSE / FPS / HUD TOGGLE
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (settings.showFps) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SimColors.HudBg,
                    border = BorderStroke(1.dp, SimColors.HudBorder)
                ) {
                    Text(
                        text = "${snapshot.fps} FPS",
                        color = SimColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier.clickable { onToggleHud() },
                shape = RoundedCornerShape(10.dp),
                color = SimColors.HudBg,
                border = BorderStroke(1.dp, SimColors.HudBorder)
            ) {
                Icon(
                    Icons.Default.VisibilityOff,
                    contentDescription = "Sembunyikan HUD",
                    tint = SimColors.TextPrimary,
                    modifier = Modifier.padding(8.dp).size(18.dp)
                )
            }

            Surface(
                modifier = Modifier.clickable { onPause() },
                shape = RoundedCornerShape(12.dp),
                color = SimColors.HudBgStrong,
                border = BorderStroke(1.dp, SimColors.HudBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.Pause, contentDescription = "Pause", tint = SimColors.TextPrimary, modifier = Modifier.size(18.dp))
                    Text("Pause", color = SimColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 3. BOTTOM-LEFT INTERACTIVE MINIMAP
        MinimapWidget(
            snapshot = snapshot,
            onClick = onOpenMap,
            modifier = Modifier.align(Alignment.BottomStart)
        )

        // 4. BOTTOM-CENTER ACTION DOCK (+ Skip Dwell CTA when at platform)
        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (snapshot.canSkipDwell) {
                Button(
                    onClick = onSkipDwell,
                    colors = ButtonDefaults.buttonColors(containerColor = SimColors.SignalGreen),
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.FastForward, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF04140A))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "Lewati tunggu (${snapshot.dwellRemainingSec.roundToInt()} dtk)",
                        color = Color(0xFF04140A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (snapshot.speedKmh < 1.5f || snapshot.doorInterlockActive) {
                DoorControlRow(
                    snapshot = snapshot,
                    onToggleLeftDoors = onToggleLeftDoors,
                    onToggleRightDoors = onToggleRightDoors
                )
            }

            BottomActionDock(
                snapshot = snapshot,
                onHornChange = onHornChange,
                onSetReverser = onSetReverser,
                onEmergencyBrake = onEmergencyBrake,
                onOpenTripInfo = onOpenTripInfo,
                onSetCamera = onSetCamera
            )
        }

        // 5. BOTTOM-RIGHT MASTER CONTROLLER (Power & Brake + Neutral + Vigilance)
        MasterControllerPanel(
            snapshot = snapshot,
            leverStyle = settings.leverStyle,
            onSetPower = onSetPower,
            onSetBrake = onSetBrake,
            onSetNeutral = onSetNeutral,
            onVigilanceAck = onVigilanceAck,
            modifier = Modifier.align(Alignment.BottomEnd)
        )
    }
}

@Composable
private fun PrimaryTelemetryPill(snapshot: SimSnapshot) {
    val notchLabel = when {
        snapshot.brakeNotch == 8 -> "EB"
        snapshot.brakeNotch > 0 -> "B${snapshot.brakeNotch}"
        snapshot.powerNotch > 0 -> "P${snapshot.powerNotch}"
        else -> "N"
    }
    val notchColor = when {
        snapshot.brakeNotch == 8 -> SimColors.EmergencyRed
        snapshot.brakeNotch > 0 -> SimColors.BrakeAmber
        snapshot.powerNotch > 0 -> SimColors.PowerCyan
        else -> SimColors.TextPrimary
    }
    val nextName = snapshot.nextScheduledStop?.station?.name ?: "Bogor"
    val distText = formatDistance(snapshot.distanceToNextStopMeters)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SimColors.HudBgStrong,
        border = BorderStroke(1.dp, SimColors.HudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Speedometer
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = snapshot.speedKmh.roundToInt().toString(),
                    color = if (snapshot.isOverspeed) SimColors.EmergencyRed else SimColors.TextPrimary,
                    fontSize = 28.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "km/h",
                    color = SimColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            // Reverser badge
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(SimColors.HudSurface)
                    .border(1.dp, SimColors.HudBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = snapshot.reverser.code,
                    color = SimColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Master Controller notch badge
            Text(
                text = notchLabel,
                color = notchColor,
                fontSize = 18.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.width(32.dp)
            )

            // Divider
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(34.dp)
                    .background(SimColors.HudBorder)
            )

            // Station progress & status prompt
            Column {
                Text(
                    text = "${snapshot.currentStation?.name ?: "Jakarta Kota"} · ${snapshot.currentStopOrder}/${snapshot.totalStops}",
                    color = SimColors.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = nextName,
                        color = SimColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = distText,
                        color = SimColors.BrakeAmber,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = snapshot.statusPrompt,
                    color = if (snapshot.emergencyLocked || snapshot.vigilanceAlertActive) SimColors.EmergencyRed else SimColors.SignalYellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SecondaryTelemetryPill(snapshot: SimSnapshot) {
    val sigColor = when (snapshot.nextSignalAspect) {
        SignalAspect.GREEN -> SimColors.SignalGreen
        SignalAspect.YELLOW -> SimColors.SignalYellow
        SignalAspect.RED -> SimColors.EmergencyRed
    }
    val upcomingStr = if (snapshot.upcomingSpeedLimitKmh != null && snapshot.distanceToSpeedLimitMeters != null) {
        " → ${snapshot.upcomingSpeedLimitKmh} · ${formatDistance(snapshot.distanceToSpeedLimitMeters)}"
    } else ""

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SimColors.HudBg,
        border = BorderStroke(1.dp, SimColors.HudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = BogorLineRoute.formatClock(snapshot.simTimeSeconds),
                color = SimColors.TextPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Text("│", color = SimColors.HudBorder, fontSize = 11.sp)
            Text(
                text = "Batas ${snapshot.speedLimitKmh} km/h$upcomingStr",
                color = if (snapshot.isOverspeed) SimColors.EmergencyRed else SimColors.BrakeAmber,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text("│", color = SimColors.HudBorder, fontSize = 11.sp)
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(sigColor)
            )
            Text(
                text = "${snapshot.nextSignalAspect.label} ${formatDistance(snapshot.distanceToNextSignalMeters)}",
                color = SimColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TimetablePill(snapshot: SimSnapshot) {
    val next = snapshot.nextScheduledStop ?: return
    val deltaSec = snapshot.scheduleDeltaSeconds.roundToInt()
    val punctuality = when {
        deltaSec > 45 -> "+${deltaSec}d Lambat"
        deltaSec < -45 -> "${deltaSec}d Cepat"
        else -> "Tepat"
    }
    val punctColor = if (deltaSec > 45) SimColors.BrakeAmber else SimColors.SignalGreen

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SimColors.HudBg,
        border = BorderStroke(1.dp, SimColors.HudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${next.station.code} ${next.station.name}",
                color = SimColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Datang ${BogorLineRoute.formatClock(next.arrivalTimeSec)}",
                color = SimColors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "· $punctuality",
                color = punctColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun GuideHintPill(hint: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xD91A2942),
        border = BorderStroke(1.dp, SimColors.PowerCyan.copy(alpha = 0.55f))
    ) {
        Text(
            text = hint,
            color = SimColors.TextPrimary,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SfAlignmentPill(snapshot: SimSnapshot) {
    val err = snapshot.distanceToNextStopMeters
    val isStopped = snapshot.doorsOpen && snapshot.lastStopAccuracyMeters != null
    val label = if (isStopped) {
        val acc = snapshot.lastStopAccuracyMeters ?: 0f
        "SF ${snapshot.activeSfCount} · ${snapshot.lastStopRating} (${String.format("%+.1f", acc)} m)"
    } else {
        val distStr = if (err >= 0f) "−${err.roundToInt()} m" else "+${abs(err).roundToInt()} m LEWAT"
        "SF ${snapshot.activeSfCount} · $distStr"
    }
    val accent = when {
        isStopped && snapshot.lastStopRating == "Sempurna" -> SimColors.SignalGreen
        isStopped -> SimColors.BrakeAmber
        abs(err) <= 2.0f -> SimColors.SignalGreen
        err < -8.0f -> SimColors.EmergencyRed
        abs(err) <= 8.0f -> SimColors.PowerCyan
        else -> SimColors.BrakeAmber
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xE0111B2B),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.78f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = label,
                color = accent,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun DoorControlRow(
    snapshot: SimSnapshot,
    onToggleLeftDoors: () -> Unit,
    onToggleRightDoors: () -> Unit
) {
    val expectLeft = snapshot.expectedDoorSide == PlatformSide.LEFT || snapshot.expectedDoorSide == PlatformSide.BOTH
    val expectRight = snapshot.expectedDoorSide == PlatformSide.RIGHT || snapshot.expectedDoorSide == PlatformSide.BOTH

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SimColors.HudBgStrong,
        border = BorderStroke(
            1.dp,
            if (snapshot.doorInterlockActive) SimColors.BrakeAmber.copy(alpha = 0.85f) else SimColors.HudBorder
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DoorToggleChip(
                label = if (snapshot.leftDoorsOpen) "◀ Pintu Kiri BUKA" else "◀ Pintu Kiri",
                isOpen = snapshot.leftDoorsOpen,
                highlightExpected = expectLeft && !snapshot.leftDoorsOpen,
                onClick = onToggleLeftDoors
            )
            if (snapshot.doorInterlockActive) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = "Door Interlock",
                        tint = SimColors.BrakeAmber,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        "INTERLOCK",
                        color = SimColors.BrakeAmber,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            DoorToggleChip(
                label = if (snapshot.rightDoorsOpen) "Pintu Kanan BUKA ▶" else "Pintu Kanan ▶",
                isOpen = snapshot.rightDoorsOpen,
                highlightExpected = expectRight && !snapshot.rightDoorsOpen,
                onClick = onToggleRightDoors
            )
        }
    }
}

@Composable
private fun DoorToggleChip(
    label: String,
    isOpen: Boolean,
    highlightExpected: Boolean,
    onClick: () -> Unit
) {
    val bg = when {
        isOpen -> SimColors.BrakeAmber.copy(alpha = 0.28f)
        highlightExpected -> SimColors.SignalGreen.copy(alpha = 0.16f)
        else -> SimColors.HudSurface
    }
    val border = when {
        isOpen -> SimColors.BrakeAmber
        highlightExpected -> SimColors.SignalGreen.copy(alpha = 0.72f)
        else -> SimColors.HudBorder
    }
    val fg = when {
        isOpen -> SimColors.BrakeAmber
        highlightExpected -> SimColors.SignalGreen
        else -> SimColors.TextPrimary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MinimapWidget(
    snapshot: SimSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gradeSign = if (snapshot.gradePercent >= 0f) "+" else ""
    val gradeStr = String.format("%s%.2f%%", gradeSign, snapshot.gradePercent)
    val nextSt = snapshot.nextScheduledStop?.station

    Surface(
        modifier = modifier
            .width(126.dp)
            .height(92.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = SimColors.HudBgStrong,
        border = BorderStroke(1.dp, SimColors.HudBorder)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                val centerPose = TrackSpline.sample(snapshot.distanceMeters)
                val pts = TrackSpline.sampleMinimapWindow(snapshot.distanceMeters, 1_500f, 90f)
                val cx = size.width * 0.5f
                val cy = size.height * 0.58f
                val scale = (size.minDimension / 2_400f)

                if (pts.size >= 2) {
                    val path = Path()
                    pts.forEachIndexed { idx, p ->
                        val sx = cx + (p.x - centerPose.x) * scale
                        val sy = cy + (p.z - centerPose.z) * scale
                        if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                    }
                    drawPath(path, color = SimColors.CommuterRed, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
                }

                // Nearby station markers
                for (st in BogorLineRoute.stations) {
                    if (abs(st.distanceMeters - snapshot.distanceMeters) <= 1_600f) {
                        val sp = TrackSpline.sample(st.distanceMeters)
                        val sx = cx + (sp.x - centerPose.x) * scale
                        val sy = cy + (sp.z - centerPose.z) * scale
                        drawCircle(Color.White, radius = 4.2f, center = Offset(sx, sy))
                        drawCircle(SimColors.CommuterRed, radius = 2.4f, center = Offset(sx, sy))
                    }
                }

                // Live player train dot + true North-Up heading arrow
                val hFx = centerPose.fwdX * snapshot.direction
                val hFz = centerPose.fwdZ * snapshot.direction
                drawLine(
                    color = SimColors.PowerCyan,
                    start = Offset(cx, cy),
                    end = Offset(cx + hFx * 13f, cy + hFz * 13f),
                    strokeWidth = 3.2f,
                    cap = StrokeCap.Round
                )
                drawCircle(SimColors.PowerCyan, radius = 5.5f, center = Offset(cx, cy))
                drawCircle(Color.White, radius = 2.3f, center = Offset(cx, cy))
            }

            // Header bar: next station code + grade %
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xAA0A1220))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${nextSt?.code ?: "B26"} ${nextSt?.name ?: ""}",
                    color = SimColors.TextPrimary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = gradeStr,
                    color = SimColors.BrakeAmber,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Footer: map tap hint + compass N
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Peta", color = SimColors.TextMuted, fontSize = 9.sp)
                Text("N", color = SimColors.BrakeAmber, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BottomActionDock(
    snapshot: SimSnapshot,
    onHornChange: (Boolean) -> Unit,
    onSetReverser: (Reverser) -> Unit,
    onEmergencyBrake: () -> Unit,
    onOpenTripInfo: () -> Unit,
    onSetCamera: (CameraMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SimColors.HudBgStrong,
        border = BorderStroke(1.dp, SimColors.HudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Press-and-hold Horn button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (snapshot.hornActive) SimColors.BrakeAmber.copy(alpha = 0.35f) else Color.Transparent)
                    .border(
                        1.dp,
                        if (snapshot.hornActive) SimColors.BrakeAmber else Color.Transparent,
                        RoundedCornerShape(10.dp)
                    )
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            onHornChange(true)
                            waitForUpOrCancellation()
                            onHornChange(false)
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Campaign, contentDescription = "Klakson", tint = SimColors.TextPrimary, modifier = Modifier.size(17.dp))
                    Text("Klakson", color = SimColors.TextPrimary, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                }
            }

            DockButton(
                icon = Icons.Default.ArrowUpward,
                label = "Maju",
                active = snapshot.reverser == Reverser.FORWARD,
                activeTint = SimColors.PowerCyan,
                onClick = { onSetReverser(Reverser.FORWARD) }
            )
            DockButton(
                icon = Icons.Default.ArrowDownward,
                label = "Mundur",
                active = snapshot.reverser == Reverser.REVERSE,
                activeTint = SimColors.PowerCyan,
                onClick = { onSetReverser(Reverser.REVERSE) }
            )
            DockButton(
                icon = Icons.Default.Warning,
                label = "Darurat",
                active = snapshot.emergencyLocked,
                activeTint = SimColors.EmergencyRed,
                baseBg = SimColors.EmergencyRed.copy(alpha = 0.22f),
                onClick = onEmergencyBrake
            )
            DockButton(
                icon = Icons.Default.Info,
                label = "Info KA",
                active = false,
                activeTint = SimColors.PowerCyan,
                onClick = onOpenTripInfo
            )
            DockButton(
                icon = Icons.Default.DirectionsTransit,
                label = "Kabin",
                active = snapshot.cameraMode == CameraMode.CAB,
                activeTint = Color.White,
                invertedActive = true,
                onClick = { onSetCamera(CameraMode.CAB) }
            )
            DockButton(
                icon = Icons.Default.Videocam,
                label = "Luar",
                active = snapshot.cameraMode == CameraMode.EXTERIOR,
                activeTint = Color.White,
                invertedActive = true,
                onClick = { onSetCamera(CameraMode.EXTERIOR) }
            )
            DockButton(
                icon = Icons.Default.OpenWith,
                label = "Freecam",
                active = snapshot.cameraMode == CameraMode.FREECAM,
                activeTint = Color.White,
                invertedActive = true,
                onClick = { onSetCamera(CameraMode.FREECAM) }
            )
        }
    }
}

@Composable
private fun DockButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeTint: Color,
    baseBg: Color = Color.Transparent,
    invertedActive: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        active && invertedActive -> Color(0xFFF1F5F9)
        active -> activeTint.copy(alpha = 0.28f)
        else -> baseBg
    }
    val contentCol = when {
        active && invertedActive -> Color(0xFF0A1220)
        active -> activeTint
        else -> SimColors.TextPrimary
    }
    val borderCol = if (active) activeTint else Color.Transparent

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = contentCol, modifier = Modifier.size(17.dp))
        Text(label, color = contentCol, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MasterControllerPanel(
    snapshot: SimSnapshot,
    leverStyle: LeverStyle,
    onSetPower: (Int) -> Unit,
    onSetBrake: (Int) -> Unit,
    onSetNeutral: () -> Unit,
    onVigilanceAck: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.width(126.dp),
        shape = RoundedCornerShape(14.dp),
        color = SimColors.HudBgStrong,
        border = BorderStroke(1.dp, SimColors.HudBorder)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leverStyle == LeverStyle.SLIDER) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(142.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    VerticalNotchSlider(
                        title = "Power",
                        value = snapshot.powerNotch,
                        maxNotch = 5,
                        prefix = "P",
                        accentColor = SimColors.PowerCyan,
                        enabled = !snapshot.emergencyLocked && !snapshot.doorsOpen,
                        onValueChange = onSetPower
                    )
                    VerticalNotchSlider(
                        title = "Rem",
                        value = snapshot.brakeNotch,
                        maxNotch = 8,
                        prefix = "B",
                        accentColor = if (snapshot.brakeNotch == 8) SimColors.EmergencyRed else SimColors.BrakeAmber,
                        enabled = !snapshot.emergencyLocked,
                        onValueChange = onSetBrake
                    )
                }
            } else {
                // Discrete Step Buttons (+/-) mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StepLeverColumn(
                        title = "Power",
                        label = "P${snapshot.powerNotch}",
                        color = SimColors.PowerCyan,
                        onPlus = { onSetPower(snapshot.powerNotch + 1) },
                        onMinus = { onSetPower(snapshot.powerNotch - 1) }
                    )
                    StepLeverColumn(
                        title = "Rem",
                        label = if (snapshot.brakeNotch == 8) "EB" else "B${snapshot.brakeNotch}",
                        color = if (snapshot.brakeNotch == 8) SimColors.EmergencyRed else SimColors.BrakeAmber,
                        onPlus = { onSetBrake(snapshot.brakeNotch + 1) },
                        onMinus = { onSetBrake(snapshot.brakeNotch - 1) }
                    )
                }
            }

            // Neutral / Reset EB button
            val canReleaseEb = snapshot.emergencyLocked && snapshot.speedKmh < 0.6f
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSetNeutral() },
                shape = RoundedCornerShape(8.dp),
                color = when {
                    canReleaseEb -> SimColors.BrakeAmber
                    snapshot.emergencyLocked -> SimColors.HudSurface.copy(alpha = 0.5f)
                    else -> SimColors.HudSurface
                },
                border = BorderStroke(1.dp, if (canReleaseEb) SimColors.SignalYellow else SimColors.HudBorder)
            ) {
                Text(
                    text = if (snapshot.emergencyLocked) "Lepas EB" else "Netral",
                    color = if (canReleaseEb) Color(0xFF1A1002) else SimColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 5.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }

            // Vigilance button (pulses red when deadman check triggers!)
            val vigAlert = snapshot.vigilanceAlertActive
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onVigilanceAck() },
                shape = RoundedCornerShape(8.dp),
                color = if (vigAlert) SimColors.EmergencyRed else SimColors.HudSurface,
                border = BorderStroke(1.dp, if (vigAlert) Color.White else SimColors.HudBorder)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 5.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.TouchApp,
                        contentDescription = "Vigilance",
                        tint = if (vigAlert) Color.White else SimColors.TextMuted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (vigAlert) "TEKAN ${snapshot.vigilanceCountdownSec.roundToInt()}s" else "Vigilance",
                        color = if (vigAlert) Color.White else SimColors.TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalNotchSlider(
    title: String,
    value: Int,
    maxNotch: Int,
    prefix: String,
    accentColor: Color,
    enabled: Boolean,
    onValueChange: (Int) -> Unit
) {
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    val alpha = if (enabled) 1f else 0.45f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(50.dp)
    ) {
        Text(title, color = accentColor.copy(alpha = alpha), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .width(42.dp)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled, maxNotch) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            val frac = (1f - (offset.y / trackHeightPx)).coerceIn(0f, 1f)
                            onValueChange((frac * maxNotch).roundToInt())
                        },
                        onVerticalDrag = { change, _ ->
                            val frac = (1f - (change.position.y / trackHeightPx)).coerceIn(0f, 1f)
                            onValueChange((frac * maxNotch).roundToInt())
                        }
                    )
                }
                .pointerInput(enabled, maxNotch) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val frac = (1f - (down.position.y / trackHeightPx)).coerceIn(0f, 1f)
                        onValueChange((frac * maxNotch).roundToInt())
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val padY = 10f
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

                // Rail track line
                drawLine(
                    color = Color(0x5594A3B8),
                    start = Offset(cx, padY),
                    end = Offset(cx, size.height - padY),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )

                // Notch ticks
                for (n in 0..maxNotch) {
                    val ty = (size.height - padY) - (n.toFloat() / maxNotch) * usableH
                    drawLine(
                        color = if (n <= value) accentColor.copy(alpha = alpha) else Color(0x6694A3B8),
                        start = Offset(cx - 10f, ty),
                        end = Offset(cx + 10f, ty),
                        strokeWidth = 2.5f
                    )
                }

                // Active filled stem
                val handleY = (size.height - padY) - (value.toFloat() / maxNotch) * usableH
                drawLine(
                    color = accentColor.copy(alpha = alpha),
                    start = Offset(cx, size.height - padY),
                    end = Offset(cx, handleY),
                    strokeWidth = 7f,
                    cap = StrokeCap.Round
                )

                // Tactile horizontal lever handle knob
                drawRoundRect(
                    color = accentColor.copy(alpha = alpha),
                    topLeft = Offset(cx - 15f, handleY - 6f),
                    size = androidx.compose.ui.geometry.Size(30f, 12f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (prefix == "B" && value == 8) "EB" else "$prefix$value",
            color = accentColor.copy(alpha = alpha),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun StepLeverColumn(
    title: String,
    label: String,
    color: Color,
    onPlus: () -> Unit,
    onMinus: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Surface(
            modifier = Modifier.size(44.dp, 36.dp).clickable { onPlus() },
            shape = RoundedCornerShape(8.dp),
            color = color.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, color)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("+", color = color, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Text(label, color = color, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold)
        Surface(
            modifier = Modifier.size(44.dp, 36.dp).clickable { onMinus() },
            shape = RoundedCornerShape(8.dp),
            color = SimColors.HudSurface,
            border = BorderStroke(1.dp, SimColors.HudBorder)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("−", color = SimColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

fun formatDistance(meters: Float): String {
    val absM = abs(meters)
    val sign = if (meters < -0.5f) "-" else ""
    return if (absM >= 1000f) {
        String.format("%s%.2f km", sign, absM / 1000f)
    } else {
        "$sign${absM.roundToInt()} m"
    }
}
