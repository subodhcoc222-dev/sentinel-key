package com.sentinel.key.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sentinel.key.ui.theme.SentinelPalette
import com.sentinel.key.ui.theme.SentinelTypeStyles
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.ceil

/**
 * Draws the 1dp recessed frame plus 9dp L-shaped corner targeting reticle brackets.
 */
fun Modifier.reticleBorder(
    borderColor: Color = SentinelPalette.BorderSubtle,
    reticleColor: Color = SentinelPalette.ReticleBracket,
    bracketLength: Dp = 9.dp,
    cornerRadius: Dp = 5.dp,
    borderWidth: Dp = 1.dp,
    reticleStrokeWidth: Dp = 1.6.dp
): Modifier = this.drawWithContent {
    drawContent()

    val bw = borderWidth.toPx()
    val r = cornerRadius.toPx()
    val half = bw / 2f

    drawRoundRect(
        color = borderColor,
        topLeft = Offset(half, half),
        size = Size(size.width - bw, size.height - bw),
        cornerRadius = CornerRadius(r, r),
        style = Stroke(width = bw)
    )

    val len = bracketLength.toPx()
    val rw = reticleStrokeWidth.toPx()
    val inset = rw / 2f
    val w = size.width
    val h = size.height

    // Top-Left bracket
    drawLine(reticleColor, Offset(inset, len), Offset(inset, inset), rw, StrokeCap.Square)
    drawLine(reticleColor, Offset(inset, inset), Offset(len, inset), rw, StrokeCap.Square)

    // Top-Right bracket
    drawLine(reticleColor, Offset(w - len, inset), Offset(w - inset, inset), rw, StrokeCap.Square)
    drawLine(reticleColor, Offset(w - inset, inset), Offset(w - inset, len), rw, StrokeCap.Square)

    // Bottom-Left bracket
    drawLine(reticleColor, Offset(inset, h - len), Offset(inset, h - inset), rw, StrokeCap.Square)
    drawLine(reticleColor, Offset(inset, h - inset), Offset(len, h - inset), rw, StrokeCap.Square)

    // Bottom-Right bracket
    drawLine(reticleColor, Offset(w - len, h - inset), Offset(w - inset, h - inset), rw, StrokeCap.Square)
    drawLine(reticleColor, Offset(w - inset, h - len), Offset(w - inset, h - inset), rw, StrokeCap.Square)
}

/**
 * Full-screen #050709 Void background with subtle 24dp micro-grid overlay (3% white opacity).
 */
@Composable
fun MicroGridBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SentinelPalette.VoidBg)
            .drawBehind {
                val step = 24.dp.toPx()
                val gridColor = Color.White.copy(alpha = 0.03f)
                val stroke = 1f

                var x = 0f
                while (x <= size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), stroke)
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), stroke)
                    y += step
                }
            },
        content = content
    )
}

/**
 * Standard Obsidian Phantom module card chassis (#0B0F14, 5dp radius, reticle brackets).
 */
@Composable
fun HudModuleChassis(
    modifier: Modifier = Modifier,
    reticleColor: Color = SentinelPalette.ReticleBracket,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(5.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SentinelPalette.Chassis)
            .reticleBorder(
                borderColor = SentinelPalette.BorderSubtle,
                reticleColor = reticleColor
            )
            .padding(14.dp),
        content = content
    )
}

/**
 * Recessed telemetry well (#070A0E) with optional 45-degree diagonal hazard stripes
 * used behind locked/masked code displays.
 */
@Composable
fun TelemetryCodeWell(
    showHazardStripes: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SentinelPalette.TelemetryWell)
            .border(1.dp, accentColor.copy(alpha = 0.35f), shape)
            .drawBehind {
                if (showHazardStripes) {
                    clipRect {
                        val stripeColor = SentinelPalette.Amber.copy(alpha = 0.07f)
                        val strokeWidth = 7.dp.toPx()
                        val spacing = 18.dp.toPx()
                        val diagonalSpan = size.width + size.height
                        var offset = -size.height
                        while (offset < diagonalSpan) {
                            drawLine(
                                color = stripeColor,
                                start = Offset(offset, size.height),
                                end = Offset(offset + size.height, 0f),
                                strokeWidth = strokeWidth
                            )
                            offset += spacing
                        }
                    }
                }
            }
            .padding(horizontal = 14.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * 16-segment LED matrix TOTP countdown bar:
 * Cyan (> 10s), Amber (6-10s), Crimson (<= 5s).
 */
@Composable
fun TotpLedBar(
    remainingSeconds: Int,
    progress: Float,
    modifier: Modifier = Modifier,
    segments: Int = 16
) {
    val activeColor = when {
        remainingSeconds <= 5 -> SentinelPalette.Crimson
        remainingSeconds <= 10 -> SentinelPalette.Amber
        else -> SentinelPalette.Cyan
    }
    val inactiveColor = SentinelPalette.Elevated
    val litCount = ceil((progress.coerceIn(0f, 1f) * segments)).toInt().coerceIn(0, segments)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
        ) {
            val gap = 3.dp.toPx()
            val totalGap = gap * (segments - 1)
            val segWidth = ((size.width - totalGap) / segments).coerceAtLeast(1f)
            val radius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())

            for (i in 0 until segments) {
                val left = i * (segWidth + gap)
                val color = if (i < litCount) activeColor else inactiveColor
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(segWidth, size.height),
                    cornerRadius = radius
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "${remainingSeconds.toString().padStart(2, '0')}S",
            style = SentinelTypeStyles.MonoBadge,
            color = activeColor
        )
    }
}

/**
 * Tactical 5-second continuous Hold-to-Reveal shutter button with segmented progress fill.
 */
@Composable
fun HoldToRevealShutterButton(
    enabled: Boolean,
    onHoldCompleted: () -> Unit,
    modifier: Modifier = Modifier,
    holdDurationMs: Long = 5_000L
) {
    val haptic = LocalHapticFeedback.current
    val currentOnComplete by rememberUpdatedState(onHoldCompleted)
    var isPressed by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPressed, enabled) {
        if (!isPressed || !enabled) {
            progress = 0f
            return@LaunchedEffect
        }
        val startMs = System.currentTimeMillis()
        while (isActive && isPressed && enabled) {
            val elapsed = System.currentTimeMillis() - startMs
            val fraction = (elapsed.toFloat() / holdDurationMs.toFloat()).coerceIn(0f, 1f)
            progress = fraction
            if (fraction >= 1f) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                isPressed = false
                progress = 0f
                currentOnComplete()
                break
            }
            delay(16L)
        }
    }

    val shape = RoundedCornerShape(4.dp)
    val borderColor = when {
        !enabled -> SentinelPalette.BorderSubtle
        isPressed -> SentinelPalette.Cyan
        else -> SentinelPalette.Amber
    }
    val remainingSec = ceil(((1f - progress) * holdDurationMs) / 1000.0).toInt().coerceAtLeast(1)
    val labelText = when {
        !enabled -> "SHUTTER LOCKED"
        isPressed -> "HOLDING... ${remainingSec}S"
        else -> "HOLD 5S TO REVEAL"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(if (enabled) SentinelPalette.Elevated else SentinelPalette.TelemetryWell)
            .border(1.2.dp, borderColor, shape)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    waitForUpOrCancellation()
                    isPressed = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Segmented fill canvas behind text
        Canvas(modifier = Modifier.fillMaxSize()) {
            val segCount = 20
            val gap = 2.dp.toPx()
            val segWidth = (size.width - gap * (segCount - 1)) / segCount
            val filledSegments = (progress * segCount).toInt()
            val fillColor = if (progress > 0.75f) {
                SentinelPalette.Cyan.copy(alpha = 0.30f)
            } else {
                SentinelPalette.Amber.copy(alpha = 0.28f)
            }

            for (i in 0 until filledSegments) {
                val left = i * (segWidth + gap)
                drawRect(
                    color = fillColor,
                    topLeft = Offset(left, 0f),
                    size = Size(segWidth, size.height)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            LockVectorIcon(
                unlocked = isPressed && progress > 0.8f,
                tint = if (enabled) borderColor else SentinelPalette.TextMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = labelText,
                style = SentinelTypeStyles.MonoBadge,
                color = if (enabled) SentinelPalette.TextPrimary else SentinelPalette.TextMuted
            )
        }
    }
}

/**
 * Compact tactical status badge pill.
 */
@Composable
fun HudStatusPill(
    text: String,
    accentColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, accentColor.copy(alpha = 0.55f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = SentinelTypeStyles.MonoBadge,
            color = accentColor
        )
    }
}

// -----------------------------------------------------------------------------
// Custom Crisp Canvas / Vector HUD Icons (Zero Emojis)
// -----------------------------------------------------------------------------

@Composable
fun ShieldVectorIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.14f)
            lineTo(w * 0.80f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.24f)
            lineTo(w * 0.86f, h * 0.54f)
            lineTo(w * 0.50f, h * 0.90f)
            lineTo(w * 0.14f, h * 0.54f)
            lineTo(w * 0.14f, h * 0.24f)
            close()
        }
        drawPath(path, color = tint, style = stroke)
        drawCircle(color = tint, radius = w * 0.09f, center = Offset(w * 0.50f, h * 0.44f))
        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.50f),
            end = Offset(w * 0.50f, h * 0.68f),
            strokeWidth = w * 0.09f,
            cap = StrokeCap.Square
        )
    }
}

@Composable
fun LockVectorIcon(
    unlocked: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Square, join = StrokeJoin.Miter)

        // Lock body
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.18f, h * 0.46f),
            size = Size(w * 0.64f, h * 0.44f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            style = stroke
        )

        // Shackle
        val shacklePath = Path().apply {
            if (unlocked) {
                moveTo(w * 0.32f, h * 0.46f)
                lineTo(w * 0.32f, h * 0.24f)
                lineTo(w * 0.44f, h * 0.14f)
                lineTo(w * 0.62f, h * 0.14f)
                lineTo(w * 0.72f, h * 0.24f)
            } else {
                moveTo(w * 0.32f, h * 0.46f)
                lineTo(w * 0.32f, h * 0.26f)
                lineTo(w * 0.42f, h * 0.16f)
                lineTo(w * 0.58f, h * 0.16f)
                lineTo(w * 0.68f, h * 0.26f)
                lineTo(w * 0.68f, h * 0.46f)
            }
        }
        drawPath(shacklePath, color = tint, style = stroke)
    }
}

@Composable
fun LanNodeIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.09f
        val stroke = Stroke(width = sw, cap = StrokeCap.Square)

        drawRect(tint, Offset(w * 0.34f, h * 0.12f), Size(w * 0.32f, h * 0.24f), style = stroke)
        drawRect(tint, Offset(w * 0.12f, h * 0.64f), Size(w * 0.28f, h * 0.24f), style = stroke)
        drawRect(tint, Offset(w * 0.60f, h * 0.64f), Size(w * 0.28f, h * 0.24f), style = stroke)

        drawLine(tint, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.50f, h * 0.52f), sw)
        drawLine(tint, Offset(w * 0.26f, h * 0.52f), Offset(w * 0.74f, h * 0.52f), sw)
        drawLine(tint, Offset(w * 0.26f, h * 0.52f), Offset(w * 0.26f, h * 0.64f), sw)
        drawLine(tint, Offset(w * 0.74f, h * 0.52f), Offset(w * 0.74f, h * 0.64f), sw)
    }
}

@Composable
fun BleSignalIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val rune = Path().apply {
            moveTo(w * 0.26f, h * 0.30f)
            lineTo(w * 0.74f, h * 0.70f)
            lineTo(w * 0.50f, h * 0.88f)
            lineTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.74f, h * 0.30f)
            lineTo(w * 0.26f, h * 0.70f)
        }
        drawPath(rune, color = tint, style = stroke)
    }
}

@Composable
fun CloudVaultIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val cloud = Path().apply {
            moveTo(w * 0.22f, h * 0.76f)
            lineTo(w * 0.80f, h * 0.76f)
            lineTo(w * 0.88f, h * 0.62f)
            lineTo(w * 0.80f, h * 0.46f)
            lineTo(w * 0.68f, h * 0.44f)
            lineTo(w * 0.60f, h * 0.26f)
            lineTo(w * 0.38f, h * 0.26f)
            lineTo(w * 0.28f, h * 0.42f)
            lineTo(w * 0.16f, h * 0.48f)
            lineTo(w * 0.12f, h * 0.64f)
            close()
        }
        drawPath(cloud, color = tint, style = stroke)
    }
}

@Composable
fun QrReticleIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.09f
        val stroke = Stroke(width = sw, cap = StrokeCap.Square)

        drawRect(tint, Offset(w * 0.14f, h * 0.14f), Size(w * 0.26f, h * 0.26f), style = stroke)
        drawRect(tint, Offset(w * 0.60f, h * 0.14f), Size(w * 0.26f, h * 0.26f), style = stroke)
        drawRect(tint, Offset(w * 0.14f, h * 0.60f), Size(w * 0.26f, h * 0.26f), style = stroke)
        drawRect(tint, Offset(w * 0.62f, h * 0.62f), Size(w * 0.12f, h * 0.12f))
        drawRect(tint, Offset(w * 0.76f, h * 0.76f), Size(w * 0.12f, h * 0.12f))
    }
}

@Composable
fun WarningTriIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.09f
        val stroke = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val tri = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.90f, h * 0.84f)
            lineTo(w * 0.10f, h * 0.84f)
            close()
        }
        drawPath(tri, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.50f, h * 0.38f), Offset(w * 0.50f, h * 0.60f), sw, StrokeCap.Square)
        drawCircle(tint, radius = sw * 0.65f, center = Offset(w * 0.50f, h * 0.72f))
    }
}

@Composable
fun OverflowMenuIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val r = size.width * 0.10f
        drawCircle(tint, r, Offset(cx, size.height * 0.24f))
        drawCircle(tint, r, Offset(cx, size.height * 0.50f))
        drawCircle(tint, r, Offset(cx, size.height * 0.76f))
    }
}

@Composable
fun SettingsGearIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.09f
        val stroke = Stroke(width = sw, cap = StrokeCap.Square)

        drawCircle(tint, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
        val hex = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.84f, h * 0.30f)
            lineTo(w * 0.84f, h * 0.70f)
            lineTo(w * 0.50f, h * 0.90f)
            lineTo(w * 0.16f, h * 0.70f)
            lineTo(w * 0.16f, h * 0.30f)
            close()
        }
        drawPath(hex, color = tint, style = stroke)
    }
}

@Composable
fun CloseCrossIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sw = size.width * 0.11f
        val pad = size.width * 0.22f
        drawLine(tint, Offset(pad, pad), Offset(size.width - pad, size.height - pad), sw, StrokeCap.Square)
        drawLine(tint, Offset(size.width - pad, pad), Offset(pad, size.height - pad), sw, StrokeCap.Square)
    }
}
