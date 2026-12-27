package com.turbolyon.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turbolyon.app.data.GameApp
import com.turbolyon.app.data.TelemetryMonitor
import com.turbolyon.app.data.TelemetrySnapshot
import com.turbolyon.app.data.TurboProfile
import com.turbolyon.app.data.TurboSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import com.turbolyon.app.ui.components.GlassCard
import com.turbolyon.app.ui.components.GlassHeroRing
import com.turbolyon.app.ui.components.GlassStatTile
import com.turbolyon.app.ui.components.PulsingDot
import com.turbolyon.app.ui.components.StaggeredEntrance
import com.turbolyon.app.ui.components.bouncyClick
import com.turbolyon.app.ui.theme.GlassColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    telemetry: TelemetrySnapshot,
    settings: TurboSettings,
    games: List<GameApp>,
    allApps: List<GameApp>,
    turboActive: Boolean,
    bottomContentPadding: Dp = 148.dp,
    onToggleTurbo: () -> Unit,
    onSelectDefaultProfile: (TurboProfile) -> Unit,
    onSelectGameProfile: (String, TurboProfile) -> Unit,
    onLaunchGame: (GameApp) -> Unit,
    onTogglePin: (String) -> Unit,
    onOpenAppPicker: () -> Unit,
    onToggleCustomApp: (String) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .displayCutoutPadding(),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = topInset + 16.dp,
            bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            StaggeredEntrance(index = 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Turbo Lyon",
                            fontSize = 31.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.8).sp,
                            color = GlassColors.TextPrimary
                        )
                        Spacer(Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PulsingDot(
                                color = if (turboActive) GlassColors.AccentMint else GlassColors.AccentCyan,
                                active = true,
                                size = 7.dp
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (turboActive) "Overlay HUD Active • Live" else "Ready for launch",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (turboActive) GlassColors.AccentMint else GlassColors.TextSecondary
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .bouncyClick(pressedScale = 0.92f) { onToggleTurbo() }
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    if (turboActive) {
                                        listOf(GlassColors.AccentRose, Color(0xFFF97316))
                                    } else {
                                        listOf(GlassColors.AccentCyan, GlassColors.AccentBlue, GlassColors.AccentViolet)
                                    }
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 18.dp, vertical = 11.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (turboActive) Icons.Rounded.Stop else Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = Color(0xFF040B1A),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (turboActive) "Stop" else "Turbo",
                                color = Color(0xFF040B1A),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }
            }
        }

        // Liquid-Glass Hero Dashboard with Animated RAM Gauge Ring
        item {
            StaggeredEntrance(index = 1) {
                GlassCard(
                    strong = true,
                    cornerRadius = 30.dp,
                    accentGlow = if (turboActive) GlassColors.AccentMint else GlassColors.AccentCyan,
                    contentPadding = 16.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            GlassHeroRing(
                                progressPercent = telemetry.ramPercent,
                                isTurboActive = turboActive
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (turboActive) "Gaming Session Live" else settings.defaultProfile.label,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GlassColors.TextPrimary
                                )
                                Text(
                                    text = "${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MB used",
                                    fontSize = 12.sp,
                                    color = GlassColors.TextSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(GlassColors.AccentCyan.copy(alpha = 0.16f))
                                            .border(1.dp, GlassColors.AccentCyan.copy(alpha = 0.35f), CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (telemetry.pingMs >= 0) "${telemetry.pingMs} ms" else telemetry.latencyStatus.label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = pingColor(telemetry.pingMs)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(tempColor(telemetry.batteryTempC).copy(alpha = 0.16f))
                                            .border(1.dp, tempColor(telemetry.batteryTempC).copy(alpha = 0.35f), CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = String.format("%.1f°C", telemetry.batteryTempC),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tempColor(telemetry.batteryTempC)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassStatTile(
                                label = "TCP Latency",
                                value = if (telemetry.pingMs >= 0) "${telemetry.pingMs} ms" else "—",
                                subtext = when {
                                    telemetry.pingMs >= 0 && telemetry.jitterMs > 0 -> "±${telemetry.jitterMs} ms • ${telemetry.networkType}"
                                    telemetry.pingMs >= 0 -> "${telemetry.latencyHost} • TCP"
                                    else -> telemetry.latencyStatus.label
                                },
                                accent = pingColor(telemetry.pingMs),
                                modifier = Modifier.weight(1f)
                            )
                            GlassStatTile(
                                label = "Speed",
                                value = "↓ ${TelemetryMonitor.formatSpeed(telemetry.downloadBps)}",
                                subtext = "↑ ${TelemetryMonitor.formatSpeed(telemetry.uploadBps)}",
                                accent = GlassColors.AccentMint,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Profile Switcher
        item {
            StaggeredEntrance(index = 2) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "DEFAULT PROFILE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.9.sp,
                        color = GlassColors.TextMuted,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TurboProfile.entries.forEach { profile ->
                            val selected = settings.defaultProfile == profile
                            val bgColor by animateColorAsState(
                                targetValue = if (selected) GlassColors.AccentCyan.copy(alpha = 0.24f) else GlassColors.GlassFill,
                                animationSpec = tween(220),
                                label = "profBg"
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) GlassColors.AccentCyan.copy(alpha = 0.70f) else GlassColors.GlassBorderSubtle,
                                animationSpec = tween(220),
                                label = "profBorder"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .bouncyClick(pressedScale = 0.94f) { onSelectDefaultProfile(profile) }
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(bgColor)
                                    .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                                    .padding(vertical = 11.dp, horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = profile.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) GlassColors.AccentCyan else GlassColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Game Hub Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "GAME HUB (${games.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = GlassColors.TextMuted,
                    modifier = Modifier.padding(start = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(GlassColors.GlassFill)
                        .border(1.dp, GlassColors.GlassBorderSubtle, CircleShape)
                        .clickable {
                            onOpenAppPicker()
                            showPicker = true
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add app",
                        tint = GlassColors.AccentCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Add App",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassColors.AccentCyan
                    )
                }
            }
        }

        if (games.isEmpty()) {
            item {
                GlassCard(cornerRadius = 24.dp, contentPadding = 22.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "No games detected yet",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassColors.TextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Tap “Add App” above to include any game or app in Turbo Lyon.",
                            fontSize = 13.sp,
                            color = GlassColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            items(games, key = { it.packageName }) { game ->
                GameRowCard(
                    game = game,
                    onLaunch = { onLaunchGame(game) },
                    onTogglePin = { onTogglePin(game.packageName) },
                    onSelectProfile = { profile -> onSelectGameProfile(game.packageName, profile) }
                )
            }
        }
    }

    if (showPicker) {
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF0D1428),
            contentColor = GlassColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "Add Apps to Game Hub",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassColors.TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Tap any app to include or remove it from Turbo Lyon.",
                    fontSize = 12.5.sp,
                    color = GlassColors.TextSecondary
                )
                Spacer(Modifier.height(14.dp))
                LazyColumn(
                    modifier = Modifier.height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(allApps, key = { it.packageName }) { appItem ->
                        GlassCard(
                            cornerRadius = 18.dp,
                            contentPadding = 12.dp,
                            onClick = { onToggleCustomApp(appItem.packageName) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconImage(appItem.icon, appItem.label)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = appItem.label,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = GlassColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (appItem.isDetectedGame) "Detected game" else appItem.packageName,
                                        fontSize = 11.sp,
                                        color = GlassColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (appItem.isPinned) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Added",
                                        tint = GlassColors.AccentCyan,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameRowCard(
    game: GameApp,
    onLaunch: () -> Unit,
    onTogglePin: () -> Unit,
    onSelectProfile: (TurboProfile) -> Unit
) {
    GlassCard(cornerRadius = 22.dp, contentPadding = 14.dp, onClick = onLaunch) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconImage(game.icon, game.label)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = game.label,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (game.isPinned) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = GlassColors.AccentCyan,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${game.profile.label} • ${game.profile.subtitle}",
                        fontSize = 11.5.sp,
                        color = GlassColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { onTogglePin() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pin",
                        tint = if (game.isPinned) GlassColors.AccentCyan else GlassColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(GlassColors.AccentCyan, GlassColors.AccentViolet))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Launch",
                        tint = Color(0xFF061020),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Per-game profile selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TurboProfile.entries.forEach { profile ->
                    val selected = game.profile == profile
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) GlassColors.AccentCyan.copy(alpha = 0.20f)
                                else Color.White.copy(alpha = 0.05f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) GlassColors.AccentCyan.copy(alpha = 0.65f)
                                else Color.White.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectProfile(profile) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = profile.label,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) GlassColors.AccentCyan else GlassColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIconImage(drawable: Drawable?, contentDescription: String) {
    val bitmap = remember(drawable) { drawable?.toBitmapSafe(96) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(GlassColors.GlassFillStrong),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = contentDescription,
                tint = GlassColors.AccentCyan
            )
        }
    }
}

private fun Drawable.toBitmapSafe(sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp
}

private fun pingColor(pingMs: Int): Color = when {
    pingMs < 0 -> GlassColors.TextMuted
    pingMs <= 45 -> GlassColors.AccentMint
    pingMs <= 100 -> GlassColors.AccentAmber
    else -> GlassColors.AccentRose
}

private fun tempColor(tempC: Float): Color = when {
    tempC < 38f -> GlassColors.AccentCyan
    tempC < 43f -> GlassColors.AccentAmber
    else -> GlassColors.AccentRose
}
