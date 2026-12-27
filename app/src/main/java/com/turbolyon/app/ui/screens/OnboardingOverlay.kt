package com.turbolyon.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turbolyon.app.data.PermissionState
import com.turbolyon.app.ui.components.GlassCard
import com.turbolyon.app.ui.theme.GlassColors
import com.turbolyon.app.util.PermissionUtils

@Composable
fun OnboardingScreen(
    permissions: PermissionState,
    onRequestNotifications: () -> Unit,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val requiredGranted = listOf(
        permissions.notifications,
        permissions.overlay,
        permissions.dnd,
        permissions.writeSettings
    ).count { it }

    val allCoreGranted = requiredGranted == 4

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(listOf(GlassColors.AccentCyan, GlassColors.AccentViolet))
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = Color(0xFF061020),
                modifier = Modifier.size(38.dp)
            )
        }

        Spacer(Modifier.height(18.dp))
        Text(
            text = "Welcome to Turbo Lyon",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = GlassColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Enable permissions once so the movable Game Bar, floating apps, auto-DND & brightness lock work right away.",
            fontSize = 13.5.sp,
            color = GlassColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(GlassColors.GlassFillStrong)
                .border(1.dp, GlassColors.GlassBorder, CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text(
                text = "$requiredGranted / 4 core permissions ready",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (allCoreGranted) GlassColors.AccentMint else GlassColors.AccentCyan
            )
        }

        Spacer(Modifier.height(22.dp))

        GlassCard(cornerRadius = 26.dp, contentPadding = 10.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SetupPermRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    subtitle = "Keeps live speed & Game Bar running",
                    granted = permissions.notifications,
                    onClick = onRequestNotifications
                )
                SetupPermRow(
                    icon = Icons.Rounded.Layers,
                    title = "Display Over Other Apps",
                    subtitle = "Movable Game Bar, Mini HUD & floating apps",
                    granted = permissions.overlay,
                    onClick = { PermissionUtils.openOverlaySettings(context) }
                )
                SetupPermRow(
                    icon = Icons.Rounded.DoNotDisturbOn,
                    title = "Do Not Disturb Access",
                    subtitle = "Auto-silence calls & popups while gaming",
                    granted = permissions.dnd,
                    onClick = { PermissionUtils.openDndSettings(context) }
                )
                SetupPermRow(
                    icon = Icons.Rounded.Tune,
                    title = "Modify System Settings",
                    subtitle = "Per-game brightness & rotation lock",
                    granted = permissions.writeSettings,
                    onClick = { PermissionUtils.openWriteSettings(context) }
                )
                SetupPermRow(
                    icon = Icons.Rounded.QueryStats,
                    title = "Usage Access (Optional)",
                    subtitle = "For smarter session & game detection",
                    granted = permissions.usageAccess,
                    onClick = { PermissionUtils.openUsageAccessSettings(context) }
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // Smart "Grant Next" button if permissions remain, otherwise "Continue"
        val nextAction: Pair<String, () -> Unit> = when {
            !permissions.notifications -> "Allow Notifications" to onRequestNotifications
            !permissions.overlay -> "Allow Overlay" to { PermissionUtils.openOverlaySettings(context) }
            !permissions.dnd -> "Allow Do Not Disturb" to { PermissionUtils.openDndSettings(context) }
            !permissions.writeSettings -> "Allow System Settings" to { PermissionUtils.openWriteSettings(context) }
            else -> "Enter Turbo Lyon" to onComplete
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(listOf(GlassColors.AccentCyan, GlassColors.AccentViolet))
                )
                .clickable { nextAction.second() }
                .padding(vertical = 15.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = nextAction.first,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF061020)
            )
        }

        if (!allCoreGranted) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Continue to app (enable later in Settings)",
                fontSize = 12.5.sp,
                color = GlassColors.TextMuted,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onComplete() }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SetupPermRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (granted) GlassColors.AccentMint.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.04f)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (granted) GlassColors.AccentMint.copy(alpha = 0.20f)
                    else GlassColors.AccentCyan.copy(alpha = 0.16f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) GlassColors.AccentMint else GlassColors.AccentCyan,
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
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = if (granted) GlassColors.AccentMint else GlassColors.AccentAmber,
            modifier = Modifier.size(22.dp)
        )
    }
}
