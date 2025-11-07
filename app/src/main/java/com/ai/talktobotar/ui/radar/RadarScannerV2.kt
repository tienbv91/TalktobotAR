package com.ai.talktobotar.ui.radar

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.*

// For degree labels using native canvas text (crisp on Android)
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas

@Stable
data class RadarTarget(
    val angleDeg: Float,          // 0° at the right, CCW
    val distance: Float,          // 0..1 from center to rim
)

@Composable
fun RadarFromImage(
    modifier: Modifier = Modifier,
    size: Dp = 320.dp,
    backgroundColor: Color = Color.Transparent,
    rimColor: Color = Color(0xFF1DE26E),
    gridColor: Color = Color(0xFF1BD14C),
    sweepColor: Color = Color(0xFF00E676),
    blipColor: Color = Color(0xFF9CFFDA),
    targets: List<RadarTarget> = emptyList(),
) {
    Box(
        modifier = modifier
            .size(size)
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        RadarCanvasInternal(
            rimColor = rimColor,
            gridColor = gridColor,
            sweepColor = sweepColor,
            blipColor = blipColor,
            targets = targets
        )
    }
}

@Composable
private fun RadarCanvasInternal(
    rimColor: Color,
    gridColor: Color,
    sweepColor: Color,
    blipColor: Color,
    targets: List<RadarTarget>,
) {
    // Animations (ở scope Composable)
    val spin = rememberInfiniteTransition(label = "spin")

    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)),
        label = "angle"
    )
    val ripple by spin.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "ripple"
    )
    val dotProgress by spin.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "dotProgress"
    )

    Canvas(Modifier.fillMaxSize()) {
        val r = min(size.width, size.height) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)

        val circleRect = Rect(center = c, radius = r)
        val circlePath = Path().apply { addOval(circleRect) }

        // Background inside circle (dark greenish)
        clipPath(circlePath) { drawRect(Color(0xFF0B100C)) }

        // Outer bright green rim
        drawCircle(color = rimColor, radius = r, center = c, style = Stroke(width = 6f))

        // Grid (equal squares). Minor every step, major every 3 steps
        val step = r / 6f
        val thin = Stroke(1.2f)
        val thick = Stroke(2f)
        clipPath(circlePath) {
            var x = c.x
            while (x <= c.x + r) {
                drawLine(
                    color = gridColor.copy(alpha = 0.45f),
                    start = Offset(x, c.y - r),
                    end = Offset(x, c.y + r),
                    strokeWidth = thin.width, cap = thin.cap, pathEffect = thin.pathEffect
                )
                if (((x - c.x) / step).roundToInt() % 3 == 0) {
                    drawLine(
                        color = gridColor.copy(alpha = 0.9f),
                        start = Offset(x, c.y - r),
                        end = Offset(x, c.y + r),
                        strokeWidth = thick.width, cap = thick.cap, pathEffect = thick.pathEffect
                    )
                }
                x += step
            }
            x = c.x - step
            while (x >= c.x - r) {
                drawLine(
                    color = gridColor.copy(alpha = 0.45f),
                    start = Offset(x, c.y - r),
                    end = Offset(x, c.y + r),
                    strokeWidth = thin.width, cap = thin.cap, pathEffect = thin.pathEffect
                )
                if (((c.x - x) / step).roundToInt() % 3 == 0) {
                    drawLine(
                        color = gridColor.copy(alpha = 0.9f),
                        start = Offset(x, c.y - r),
                        end = Offset(x, c.y + r),
                        strokeWidth = thick.width, cap = thick.cap, pathEffect = thick.pathEffect
                    )
                }
                x -= step
            }
            var y = c.y
            while (y <= c.y + r) {
                drawLine(
                    color = gridColor.copy(alpha = 0.45f),
                    start = Offset(c.x - r, y),
                    end = Offset(c.x + r, y),
                    strokeWidth = thin.width, cap = thin.cap, pathEffect = thin.pathEffect
                )
                if (((y - c.y) / step).roundToInt() % 3 == 0) {
                    drawLine(
                        color = gridColor.copy(alpha = 0.9f),
                        start = Offset(c.x - r, y),
                        end = Offset(c.x + r, y),
                        strokeWidth = thick.width, cap = thick.cap, pathEffect = thick.pathEffect
                    )
                }
                y += step
            }
            y = c.y - step
            while (y >= c.y - r) {
                drawLine(
                    color = gridColor.copy(alpha = 0.45f),
                    start = Offset(c.x - r, y),
                    end = Offset(c.x + r, y),
                    strokeWidth = thin.width, cap = thin.cap, pathEffect = thin.pathEffect
                )
                if (((c.y - y) / step).roundToInt() % 3 == 0) {
                    drawLine(
                        color = gridColor.copy(alpha = 0.9f),
                        start = Offset(c.x - r, y),
                        end = Offset(c.x + r, y),
                        strokeWidth = thick.width, cap = thick.cap, pathEffect = thick.pathEffect
                    )
                }
                y -= step
            }
        }

        // Rotating sweep sector (soft layered gradient)
        val sweepWidth = 50f
        val start = angle - sweepWidth
        val alphas = listOf(0.22f, 0.16f, 0.1f)
        alphas.forEachIndexed { i, a ->
            drawArc(
                color = sweepColor.copy(alpha = a),
                startAngle = start + i * 6f,
                sweepAngle = sweepWidth,
                useCenter = true,
                topLeft = circleRect.topLeft,
                size = circleRect.size
            )
        }

        // Scanner dot running along the sweep centerline
        val sweepMidAngle = angle - sweepWidth / 2f
        val rad = Math.toRadians(sweepMidAngle.toDouble()).toFloat()
        val dotPos = c + Offset(
            r * dotProgress * kotlin.math.cos(rad),
            -r * dotProgress * kotlin.math.sin(rad)
        )
        drawCircle(color = sweepColor.copy(alpha = 0.25f), radius = r * 0.06f, center = dotPos)
        drawCircle(color = Color.White.copy(alpha = 0.75f), radius = r * 0.016f, center = dotPos)

        // Center node
        drawCircle(color = sweepColor, radius = r * 0.03f, center = c)

        // Expanding dashed ripple
        drawCircle(
            color = sweepColor.copy(alpha = 0.18f * (1f - ripple)),
            radius = r * ripple,
            center = c,
            style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f)))
        )

        // Blips: highlight when sweep is near the blip angle (±8°)
        fun normDeg(x: Float) = ((x % 360f) + 360f) % 360f
        val sweepMid = normDeg(angle - sweepWidth / 2f)

        targets.forEach { t ->
            val dist = t.distance.coerceIn(0f, 1f)
            val radT = Math.toRadians(t.angleDeg.toDouble()).toFloat()
            val pos = c + Offset(r * dist * kotlin.math.cos(radT), -r * dist * kotlin.math.sin(radT))

            val d = kotlin.math.abs(normDeg(t.angleDeg) - sweepMid).let { d0 -> min(d0, 360f - d0) }
            val boost = if (d <= 8f) 1f - (d / 8f) else 0f

            val base = r * 0.013f
            val alpha = 0.55f + 0.45f * boost
            val outerA = 0.18f + 0.3f * boost

            drawCircle(color = blipColor.copy(alpha = outerA), radius = base * 2.6f, center = pos, style = Stroke(width = 2f))
            drawCircle(color = blipColor.copy(alpha = alpha), radius = base * 1.35f, center = pos)
        }

        // Degree labels 0 / 90 / 180 / 270 placed outside rim
        drawContext.canvas.nativeCanvas.apply {
            val p = AndroidPaint().apply {
                isAntiAlias = true
                color = android.graphics.Color.rgb(0, 230, 118)
                textSize = r * 0.12f
                textAlign = AndroidPaint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            drawText("0", c.x, c.y - r - r * 0.1f, p)
            p.textAlign = AndroidPaint.Align.LEFT
            drawText("90", c.x + r + r * 0.06f, c.y + p.textSize * 0.35f, p)
            p.textAlign = AndroidPaint.Align.CENTER
            drawText("180", c.x, c.y + r + p.textSize, p)
            p.textAlign = AndroidPaint.Align.RIGHT
            drawText("270", c.x - r - r * 0.06f, c.y + p.textSize * 0.35f, p)
        }

        // Subtle inner rim highlight
        drawCircle(color = rimColor.copy(alpha = 0.6f), radius = r - 3f, center = c, style = Stroke(width = 1.6f))
    }
}


// ---------- Demo ----------
@Composable
fun RadarFromImagePreviewHost() {
    val demo by remember {
        mutableStateOf(
            listOf(
                RadarTarget(20f, 0.32f),
                RadarTarget(130f, 0.58f),
                RadarTarget(210f, 0.74f),
                RadarTarget(300f, 0.47f),
                RadarTarget(350f, 0.62f),
            )
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        RadarFromImage(size = 340.dp, targets = demo)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF101218)
@Composable
private fun RadarFromImagePreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        RadarFromImagePreviewHost()
    }
}
