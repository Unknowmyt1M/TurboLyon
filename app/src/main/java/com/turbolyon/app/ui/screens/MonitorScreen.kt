package com.turbolyon.app.ui.screens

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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turbolyon.app.data.GamingSession
import com.turbolyon.app.data.TelemetryMonitor
import com.turbolyon.app.data.TelemetrySnapshot
import com.turbolyon.app.ui.components.GlassCard
import com.turbolyon.app.ui.components.GlassSparkline
import com.turbolyon.app.ui.components.PulsingDot
import com.turbolyon.app.ui.components.StaggeredEntrance
import com.turbolyon.app.ui.theme.GlassColors

@Composable
fun MonitorScreen(
    telemetry: TelemetrySnapshot,
    pingHistory: List<Float>,
    speedHistory: List<Float>,
    tempHistory: List<Float>,
    sessions: List<GamingSession>,
    bottomContentPadding: Dp = 148.dp,
    onClearSessions: () -> Unit
) {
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
        item {
            StaggeredEntrance(index = 0) {
                Column {
                    Text(
                        text = "Live Monitor",
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.8).sp,
                        color = GlassColors.TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulsingDot(
                            color = if (telemetry.networkType == "Offline") GlassColors.AccentRose else GlassColors.AccentMint,
                            active = telemetry.networkType != "Offline",
                            size = 6.dp
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${telemetry.networkType}" +
                                (telemetry.wifiLinkMbps?.let { " • $it Mbps link" } ?: "") +
                                (telemetry.wifiRssiDbm?.let { " • $it dBm" } ?: ""),
                            fontSize = 12.5.sp,
                            color = GlassColors.TextSecondary
                        )
                    }
                }
            }
        }

        item {
            StaggeredEntrance(index = 1) {
                ChartGlassCard(
                    title = "TCP Connection Latency (${telemetry.latencyHost})",
                    value = if (telemetry.pingMs >= 0) "${telemetry.pingMs} ms" else telemetry.latencyStatus.label,
                    subtitle = if (telemetry.pingMs >= 0) "Jitter ±${telemetry.jitterMs} ms • TCP handshake" else "TCP probe unavailable",
                    accent = GlassColors.AccentCyan,
                    values = pingHistory
                )
            }
        }

        item {
            StaggeredEntrance(index = 2) {
                ChartGlassCard(
                    title = "Download Throughput",
                    value = TelemetryMonitor.formatSpeed(telemetry.downloadBps),
                    subtitle = "Upload ${TelemetryMonitor.formatSpeed(telemetry.uploadBps)}",
                    accent = GlassColors.AccentMint,
                    values = speedHistory
                )
            }
        }

        item {
            StaggeredEntrance(index = 3) {
                ChartGlassCard(
                    title = "Battery Temperature",
                    value = String.format("%.1f°C", telemetry.batteryTempC),
                    subtitle = if (telemetry.batteryTempC >= 43f) "Thermal warning — cool down" else "Healthy operating range",
                    accent = if (telemetry.batteryTempC >= 43f) GlassColors.AccentRose else GlassColors.AccentAmber,
                    values = tempHistory
                )
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SESSION HISTORY",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = GlassColors.TextMuted,
                    modifier = Modifier.padding(start = 4.dp)
                )
                if (sessions.isNotEmpty()) {
                    Text(
                        text = "Clear",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassColors.AccentRose,
                        modifier = Modifier.clickable { onClearSessions() }
                    )
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                GlassCard(cornerRadius = 22.dp, contentPadding = 18.dp) {
                    Text(
                        text = "Launch a game with Turbo Lyon to record duration, peak temperature, and average ping.",
                        fontSize = 13.sp,
                        color = GlassColors.TextSecondary
                    )
                }
            }
        } else {
            items(sessions, key = { it.id }) { session ->
                GlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.gameName,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GlassColors.TextPrimary
                            )
                            Text(
                                text = "${session.profile.label} • ${formatDuration(session.durationMs)}",
                                fontSize = 12.sp,
                                color = GlassColors.TextSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (session.avgPingMs >= 0) "${session.avgPingMs} ms avg" else "—",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GlassColors.AccentCyan
                            )
                            Text(
                                text = String.format("Peak %.1f°C", session.peakTempC),
                                fontSize = 11.5.sp,
                                color = GlassColors.AccentAmber
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartGlassCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    values: List<Float>
) {
    GlassCard(cornerRadius = 26.dp, strong = true, accentGlow = accent.copy(alpha = 0.6f), contentPadding = 16.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = GlassColors.TextSecondary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = value,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = GlassColors.TextMuted
                )
            }
            Spacer(Modifier.height(12.dp))
            GlassSparkline(
                values = values,
                accent = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(1L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return if (min >= 60) {
        "${min / 60}h ${min % 60}m"
    } else if (min > 0) {
        "${min}m ${sec}s"
    } else {
        "${sec}s"
    }
}
