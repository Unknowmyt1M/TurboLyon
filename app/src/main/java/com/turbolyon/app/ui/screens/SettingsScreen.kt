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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turbolyon.app.data.GameApp
import com.turbolyon.app.data.PermissionState
import com.turbolyon.app.data.TurboSettings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenLockRotation
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.ui.graphics.vector.ImageVector
import com.turbolyon.app.ui.components.StaggeredEntrance
import com.turbolyon.app.ui.components.bouncyClick
import com.turbolyon.app.ui.components.GlassCard
import com.turbolyon.app.ui.components.GlassSwitch
import com.turbolyon.app.ui.theme.GlassColors
import com.turbolyon.app.util.PermissionUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: TurboSettings,
    permissions: PermissionState,
    allApps: List<GameApp>,
    floatingDockPkgs: Set<String>,
    openDockPickerOnStart: Boolean,
    bottomContentPadding: Dp = 148.dp,
    onConsumeOpenDockPicker: () -> Unit,
    onLoadAllApps: () -> Unit,
    onToggleDockApp: (String) -> Unit,
    onUpdateSettings: ((TurboSettings) -> TurboSettings) -> Unit
) {
    val context = LocalContext.current
    var showDockPicker by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(openDockPickerOnStart) {
        if (openDockPickerOnStart) {
            onLoadAllApps()
            showDockPicker = true
            onConsumeOpenDockPicker()
        }
    }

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
        item {
            StaggeredEntrance(index = 0) {
                Column {
                    Text(
                        text = "Settings",
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.8).sp,
                        color = GlassColors.TextPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Liquid Glass • Zero ads • 100% on-device",
                        fontSize = 12.5.sp,
                        color = GlassColors.TextSecondary
                    )
                }
            }
        }

        // Permissions Section
        item { SectionHeader("PERMISSIONS") }
        item {
            StaggeredEntrance(index = 1) {
                GlassCard(cornerRadius = 26.dp, strong = true, contentPadding = 8.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        PermissionRow(
                            icon = Icons.Rounded.Layers,
                            accent = GlassColors.AccentCyan,
                            title = "Display Over Other Apps",
                            subtitle = "Floating Game Bar & Mini HUD",
                            granted = permissions.overlay,
                            onClick = { PermissionUtils.openOverlaySettings(context) }
                        )
                        PermissionRow(
                            icon = Icons.Rounded.DoNotDisturbOn,
                            accent = GlassColors.AccentViolet,
                            title = "Do Not Disturb Access",
                            subtitle = "Auto-silence alerts while gaming",
                            granted = permissions.dnd,
                            onClick = { PermissionUtils.openDndSettings(context) }
                        )
                        PermissionRow(
                            icon = Icons.Rounded.Tune,
                            accent = GlassColors.AccentAmber,
                            title = "Modify System Settings",
                            subtitle = "Per-game brightness & rotation lock",
                            granted = permissions.writeSettings,
                            onClick = { PermissionUtils.openWriteSettings(context) }
                        )
                        PermissionRow(
                            icon = Icons.Rounded.QueryStats,
                            accent = GlassColors.AccentBlue,
                            title = "Usage Access",
                            subtitle = "Optional session detection",
                            granted = permissions.usageAccess,
                            onClick = { PermissionUtils.openUsageAccessSettings(context) }
                        )
                        PermissionRow(
                            icon = Icons.Rounded.Apps,
                            accent = GlassColors.AccentMint,
                            title = "Edit Floating Apps Strip",
                            subtitle = "${floatingDockPkgs.size} installed apps pinned",
                            granted = false,
                            onClick = {
                                onLoadAllApps()
                                showDockPicker = true
                            }
                        )
                        PermissionRow(
                            icon = Icons.Rounded.RestartAlt,
                            accent = GlassColors.AccentRose,
                            title = "Re-open Setup Wizard",
                            subtitle = "Walk through permissions again",
                            granted = false,
                            onClick = { onUpdateSettings { s -> s.copy(onboardingDone = false) } }
                        )
                    }
                }
            }
        }

        // Gaming Automation
        item { SectionHeader("GAMING DEFAULTS") }
        item {
            GlassCard(cornerRadius = 24.dp, contentPadding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ToggleRow(
                        title = "Floating Game Bar",
                        subtitle = "Show edge-swipe sidebar while playing",
                        checked = settings.showFloatingHud,
                        onCheckedChange = { onUpdateSettings { s -> s.copy(showFloatingHud = it) } }
                    )
                    ToggleRow(
                        title = "Pin Mini HUD Pill on Launch",
                        subtitle = "Floating movable Ping • Temp • RAM pill",
                        checked = settings.showMiniHud,
                        onCheckedChange = { onUpdateSettings { s -> s.copy(showMiniHud = it) } }
                    )
                    ToggleRow(
                        title = "Sidebar on Right Edge",
                        subtitle = "Disable to dock on the left edge",
                        checked = settings.sidebarOnRight,
                        onCheckedChange = { onUpdateSettings { s -> s.copy(sidebarOnRight = it) } }
                    )
                    ToggleRow(
                        title = "Auto Do Not Disturb",
                        subtitle = "Enabled for Performance & Ultra Focus",
                        checked = settings.autoDnd,
                        onCheckedChange = { onUpdateSettings { s -> s.copy(autoDnd = it) } }
                    )
                    ToggleRow(
                        title = "Lock Screen Rotation",
                        subtitle = "Restore automatically when Turbo stops",
                        checked = settings.lockRotation,
                        onCheckedChange = { onUpdateSettings { s -> s.copy(lockRotation = it) } }
                    )
                    ToggleRow(
                        title = "Keep Screen Awake",
                        subtitle = "Prevents dimming during active sessions",
                        checked = settings.keepScreenAwake,
                        onCheckedChange = { onUpdateSettings { s -> s.copy(keepScreenAwake = it) } }
                    )
                    ToggleRow(
                        title = "Custom Gaming Brightness",
                        subtitle = "Override brightness on launch & restore on exit",
                        checked = settings.overrideBrightness,
                        onCheckedChange = { onUpdateSettings { s -> s.copy(overrideBrightness = it) } }
                    )
                    AnimatedVisibility(
                        visible = settings.overrideBrightness,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column {
                            Text(
                                text = "Brightness level: ${(settings.gamingBrightness * 100 / 255)}%",
                                fontSize = 12.sp,
                                color = GlassColors.TextSecondary
                            )
                            Slider(
                                value = settings.gamingBrightness.toFloat(),
                                onValueChange = {
                                    onUpdateSettings { s -> s.copy(gamingBrightness = it.toInt()) }
                                },
                                valueRange = 20f..255f,
                                colors = SliderDefaults.colors(
                                    thumbColor = GlassColors.AccentCyan,
                                    activeTrackColor = GlassColors.AccentCyan
                                )
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "HUD Glass Opacity: ${(settings.hudOpacity * 100).toInt()}%",
                            fontSize = 12.sp,
                            color = GlassColors.TextSecondary
                        )
                        Slider(
                            value = settings.hudOpacity,
                            onValueChange = {
                                onUpdateSettings { s -> s.copy(hudOpacity = it) }
                            },
                            valueRange = 0.45f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = GlassColors.AccentViolet,
                                activeTrackColor = GlassColors.AccentViolet
                            )
                        )
                    }
                }
            }
        }

        // Telemetry Tuning
        item { SectionHeader("TELEMETRY ENGINE") }
        item {
            GlassCard(cornerRadius = 24.dp, contentPadding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "TCP Latency Target",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassColors.TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1.1.1.1", "8.8.8.8", "9.9.9.9").forEach { host ->
                            ChoiceChip(
                                label = host,
                                selected = settings.pingHost == host,
                                onClick = { onUpdateSettings { s -> s.copy(pingHost = host) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Polling Interval",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassColors.TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3).forEach { sec ->
                            ChoiceChip(
                                label = "${sec}s",
                                selected = settings.pollingIntervalSec == sec,
                                onClick = { onUpdateSettings { s -> s.copy(pollingIntervalSec = sec) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // V2 Shizuku Roadmap Card
        item { SectionHeader("COMING IN V2") }
        item {
            GlassCard(cornerRadius = 24.dp, contentPadding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = GlassColors.AccentViolet,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Shizuku Pro Mode (V2)",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassColors.TextPrimary
                        )
                        Text(
                            text = "Planned: Real FPS frame metrics, refresh rate presets, animation scale tweaks, and standby controls — still zero root.",
                            fontSize = 12.sp,
                            color = GlassColors.TextSecondary
                        )
                    }
                }
            }
        }
    }

    if (showDockPicker) {
        val filtered = remember(allApps, searchQuery) {
            if (searchQuery.isBlank()) allApps
            else allApps.filter { it.label.contains(searchQuery, ignoreCase = true) }
        }
        ModalBottomSheet(
            onDismissRequest = { showDockPicker = false },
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
                    text = "Floating Apps Strip",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassColors.TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Pick installed apps to pin in the vertical Game Turbo side strip.",
                    fontSize = 12.5.sp,
                    color = GlassColors.TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier.height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.packageName }) { appItem ->
                        val pinned = appItem.packageName in floatingDockPkgs
                        GlassCard(
                            cornerRadius = 18.dp,
                            contentPadding = 12.dp,
                            onClick = { onToggleDockApp(appItem.packageName) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DockAppIcon(appItem.icon, appItem.label)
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
                                        text = appItem.packageName,
                                        fontSize = 11.sp,
                                        color = GlassColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (pinned) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Pinned",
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
private fun DockAppIcon(drawable: Drawable?, contentDescription: String) {
    val bmp = remember(drawable) {
        drawable?.let {
            val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            it.setBounds(0, 0, c.width, c.height)
            it.draw(c)
            b
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(GlassColors.GlassFillStrong)
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = GlassColors.TextMuted,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClick(pressedScale = 0.975f, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.18f))
                .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = GlassColors.TextSecondary
            )
        }
        Spacer(Modifier.width(8.dp))
        if (granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Granted",
                tint = GlassColors.AccentMint,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open settings",
                tint = GlassColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = GlassColors.TextSecondary
            )
        }
        Spacer(Modifier.width(10.dp))
        GlassSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .bouncyClick(pressedScale = 0.93f, onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) GlassColors.AccentCyan.copy(alpha = 0.24f) else GlassColors.GlassFill
            )
            .border(
                width = 1.dp,
                color = if (selected) GlassColors.AccentCyan.copy(alpha = 0.70f) else GlassColors.GlassBorderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) GlassColors.AccentCyan else GlassColors.TextSecondary
        )
    }
}
