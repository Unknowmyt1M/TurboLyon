package com.turbolyon.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turbolyon.app.ui.theme.GlassColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Living animated aurora glass canvas.
 * Slow drifting luminous orbs create genuine frosted-glass depth behind every card.
 */
@Composable
fun GlassBackground(content: @Composable BoxScope.() -> Unit) {
    val transition = rememberInfiniteTransition(label = "aurora")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "auroraPhase"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auroraPulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        GlassColors.DeepBg,
                        GlassColors.DeepBgMid,
                        GlassColors.DeepBgAlt,
                        Color(0xFF03060F)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            val cyanCenter = Offset(
                x = w * (0.18f + 0.08f * cos(phase)),
                y = h * (0.13f + 0.04f * sin(phase))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlassColors.OrbCyan.copy(alpha = 0.30f), Color.Transparent),
                    center = cyanCenter,
                    radius = w * 0.78f * pulse
                ),
                radius = w * 0.78f * pulse,
                center = cyanCenter
            )

            val violetCenter = Offset(
                x = w * (0.86f + 0.07f * sin(phase + 1.1f)),
                y = h * (0.30f + 0.05f * cos(phase + 0.7f))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlassColors.OrbViolet.copy(alpha = 0.25f), Color.Transparent),
                    center = violetCenter,
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = violetCenter
            )

            val indigoCenter = Offset(
                x = w * (0.35f + 0.10f * sin(phase + 2.4f)),
                y = h * (0.86f + 0.05f * cos(phase + 1.9f))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlassColors.OrbBlue.copy(alpha = 0.24f), Color.Transparent),
                    center = indigoCenter,
                    radius = w * 0.85f * pulse
                ),
                radius = w * 0.85f * pulse,
                center = indigoCenter
            )

            val mintCenter = Offset(
                x = w * (0.82f + 0.06f * cos(phase + 3.2f)),
                y = h * (0.76f + 0.04f * sin(phase + 2.8f))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlassColors.OrbEmerald.copy(alpha = 0.12f), Color.Transparent),
                    center = mintCenter,
                    radius = w * 0.56f
                ),
                radius = w * 0.56f,
                center = mintCenter
            )
        }
        content()
    }
}

/**
 * Tactile iOS-style press bounce animation for any clickable control.
 */
@Composable
fun Modifier.bouncyClick(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bouncyScale"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * Smooth staggered entrance for cards and sections.
 */
@Composable
fun StaggeredEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceAtMost(8) * 45L))
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(animationSpec = tween(360, easing = FastOutSlowInEasing)) +
            slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessLow
                ),
                initialOffsetY = { it / 4 }
            )
    ) {
        content()
    }
}

/**
 * Liquid-glass card with multi-stop specular highlight border and optional tactile spring press.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    strong: Boolean = false,
    accentGlow: Color? = null,
    contentPadding: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val baseFill = if (strong) GlassColors.GlassFillStrong else GlassColors.GlassFill

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            (accentGlow ?: Color.White).copy(alpha = if (strong) 0.48f else 0.36f),
            Color.White.copy(alpha = 0.12f),
            Color.White.copy(alpha = 0.06f),
            (accentGlow ?: Color.White).copy(alpha = 0.22f)
        )
    )
    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            (accentGlow ?: Color.White).copy(alpha = if (accentGlow != null) 0.14f else baseFill.alpha + 0.07f),
            baseFill.copy(alpha = (baseFill.alpha - 0.02f).coerceAtLeast(0.06f)),
            Color(0xFF0A1024).copy(alpha = 0.38f)
        )
    )

    val clickMod = if (onClick != null) {
        Modifier.bouncyClick(pressedScale = 0.972f, onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(clickMod)
            .clip(shape)
            .background(bgBrush, shape)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Animated circular glass gauge showing live RAM / system readiness with pulsing glow when Turbo is active.
 */
@Composable
fun GlassHeroRing(
    progressPercent: Int,
    isTurboActive: Boolean,
    modifier: Modifier = Modifier
) {
    val targetFraction = (progressPercent.coerceIn(0, 100)) / 100f
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = Spring.StiffnessVeryLow
        ),
        label = "ringProgress"
    )
    val infinite = rememberInfiniteTransition(label = "ringPulse")
    val glowAlpha by infinite.animateFloat(
        initialValue = if (isTurboActive) 0.22f else 0.08f,
        targetValue = if (isTurboActive) 0.55f else 0.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ringGlow"
    )

    Box(modifier = modifier.size(104.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 10.dp.toPx()
            val inset = strokePx / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)

            // Soft center aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isTurboActive) GlassColors.AccentMint else GlassColors.AccentCyan)
                            .copy(alpha = glowAlpha),
                        Color.Transparent
                    )
                ),
                radius = size.minDimension * 0.52f
            )

            // Background frosted track
            drawArc(
                color = Color.White.copy(alpha = 0.12f),
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Luminous progress sweep
            val sweep = 270f * animatedFraction.coerceIn(0.03f, 1f)
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        GlassColors.AccentCyan,
                        GlassColors.AccentViolet,
                        GlassColors.AccentMint,
                        GlassColors.AccentCyan
                    )
                ),
                startAngle = 135f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = progressPercent,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(150))
                },
                label = "ramPctAnim"
            ) { pct ->
                Text(
                    text = "$pct%",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassColors.TextPrimary
                )
            }
            Text(
                text = "RAM",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                color = if (isTurboActive) GlassColors.AccentMint else GlassColors.TextMuted
            )
        }
    }
}

/**
 * iOS-style glowing status indicator dot that pulses gently when active.
 */
@Composable
fun PulsingDot(color: Color, active: Boolean = true, size: Dp = 8.dp) {
    val infinite = rememberInfiniteTransition(label = "dotPulse")
    val scale by infinite.animateFloat(
        initialValue = if (active) 0.85f else 1f,
        targetValue = if (active) 1.35f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotScale"
    )
    Box(modifier = Modifier.size(size * 1.8f), contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(size * scale)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.30f))
            )
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
        )
    }
}

/**
 * iOS-inspired spring toggle switch with smooth glow when checked.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) GlassColors.AccentCyan else Color.White.copy(alpha = 0.14f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "switchThumb"
    )
    Box(
        modifier = modifier
            .width(52.dp)
            .height(31.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(
                1.dp,
                if (checked) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.22f),
                CircleShape
            )
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(25.dp)
                .clip(CircleShape)
                .background(if (checked) Color(0xFF040C1C) else Color.White)
        )
    }
}

/**
 * Floating iOS-style pill bottom navigation dock with smooth label expansion & specular rim.
 */
@Composable
fun GlassBottomDock(
    items: List<Triple<String, ImageVector, Int>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(34.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD9101933), Color(0xE60A1024))
                ),
                shape
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.42f),
                        Color.White.copy(alpha = 0.12f),
                        GlassColors.AccentCyan.copy(alpha = 0.22f)
                    )
                ),
                shape = shape
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { (label, icon, index) ->
            val selected = index == selectedIndex
            val pillBg by animateColorAsState(
                targetValue = if (selected) GlassColors.AccentCyan.copy(alpha = 0.22f) else Color.Transparent,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "dockPill"
            )
            val tint by animateColorAsState(
                targetValue = if (selected) GlassColors.AccentCyan else GlassColors.TextMuted,
                animationSpec = tween(220),
                label = "dockTint"
            )
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.08f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "dockIconScale"
            )
            Row(
                modifier = Modifier
                    .weight(if (selected) 1.35f else 1f)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                    .clip(RoundedCornerShape(26.dp))
                    .background(pillBg)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) GlassColors.AccentCyan.copy(alpha = 0.40f) else Color.Transparent,
                        shape = RoundedCornerShape(26.dp)
                    )
                    .bouncyClick(pressedScale = 0.92f) { onSelect(index) }
                    .padding(vertical = 11.dp, horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier
                        .size(21.dp)
                        .scale(iconScale)
                )
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(tween(220)) + expandHorizontally(spring(stiffness = Spring.StiffnessMediumLow)),
                    exit = fadeOut(tween(140)) + shrinkHorizontally(tween(140))
                ) {
                    Row {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = label,
                            color = GlassColors.AccentCyan,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Animated glass stat readout tile with accent tint and smooth numeric updates.
 */
@Composable
fun GlassStatTile(
    label: String,
    value: String,
    subtext: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        cornerRadius = 20.dp,
        accentGlow = accent.copy(alpha = 0.55f),
        contentPadding = 13.dp
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label.uppercase(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = GlassColors.TextMuted,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(6.dp))
            AnimatedContent(
                targetState = value,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically { it / 4 }) togetherWith fadeOut(tween(120))
                },
                label = "statVal"
            ) { current ->
                Text(
                    text = current,
                    fontSize = 18.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassColors.TextPrimary,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtext,
                fontSize = 11.sp,
                color = accent.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Smooth cubic-Bezier sparkline chart with guide lines, luminous gradient area,
 * and pulsing live end-point indicator.
 */
@Composable
fun GlassSparkline(
    values: List<Float>,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "sparkPulse")
    val pulseRadius by infinite.animateFloat(
        initialValue = 5f,
        targetValue = 11f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sparkDot"
    )

    Canvas(modifier = modifier) {
        val h = size.height
        val w = size.width

        // Subtle horizontal glass gridlines
        listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
            drawLine(
                color = Color.White.copy(alpha = 0.06f),
                start = Offset(0f, h * frac),
                end = Offset(w, h * frac),
                strokeWidth = 1.dp.toPx()
            )
        }

        if (values.size < 2) return@Canvas
        val minVal = values.minOrNull() ?: 0f
        val maxVal = (values.maxOrNull() ?: 1f).coerceAtLeast(minVal + 1f)
        val range = maxVal - minVal
        val stepX = w / (values.size - 1).coerceAtLeast(1)

        val points = values.mapIndexed { idx, v ->
            val x = idx * stepX
            val normalized = (v - minVal) / range
            val y = h - (normalized * h * 0.80f) - h * 0.10f
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = 0.36f), accent.copy(alpha = 0.04f), Color.Transparent)
            )
        )
        // Soft outer glow stroke
        drawPath(
            path = linePath,
            color = accent.copy(alpha = 0.30f),
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Crisp inner line
        drawPath(
            path = linePath,
            color = accent,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Pulsing live end-point marker
        val last = points.last()
        drawCircle(
            color = accent.copy(alpha = 0.28f),
            radius = pulseRadius.dp.toPx(),
            center = last
        )
        drawCircle(
            color = Color.White,
            radius = 3.5.dp.toPx(),
            center = last
        )
    }
}
