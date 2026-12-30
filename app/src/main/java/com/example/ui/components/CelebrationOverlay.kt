package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ForestGreenPrimary
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.MintAccent
import com.example.ui.theme.PureWhite
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class ConfettiParticle(
    val angleRad: Float,
    val speedFactor: Float,
    val sizeDp: Float,
    val color: Color,
    val isRect: Boolean,
    val initialRotation: Float,
    val spinDegrees: Float
)

@Composable
fun CelebrationOverlay(
    visible: Boolean,
    message: String = "",
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val progress = remember { Animatable(0f) }

    val particles = remember {
        val palette = listOf(
            Color(0xFF10B981), // Emerald
            Color(0xFF34D399), // Mint
            Color(0xFFF59E0B), // Gold
            Color(0xFFFBBF24), // Bright Gold
            Color(0xFF3B82F6), // Sky Blue
            Color(0xFFA78BFA), // Soft Violet
            Color(0xFFF472B6), // Rose Pink
            Color(0xFFFFFFFF)  // Pure Sparkle
        )
        List(28) { idx ->
            val goldenStep = idx * 2.399963f // Golden angle dispersion for uniform burst
            val angle = (idx.toFloat() / 28f) * (2f * PI.toFloat()) + (sin(goldenStep) * 0.14f)
            val speed = 0.55f + ((idx * 37) % 100) / 140f
            val size = 5f + ((idx * 19) % 6).toFloat()
            ConfettiParticle(
                angleRad = angle,
                speedFactor = speed,
                sizeDp = size,
                color = palette[idx % palette.size],
                isRect = idx % 2 == 0,
                initialRotation = ((idx * 47) % 360).toFloat(),
                spinDegrees = if (idx % 2 == 0) 240f + (idx % 5) * 45f else -(200f + (idx % 4) * 50f)
            )
        }
    }

    LaunchedEffect(visible, message, animationsEnabled) {
        if (!visible) {
            progress.snapTo(0f)
            return@LaunchedEffect
        }
        if (!animationsEnabled) {
            onFinished()
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1400, easing = LinearEasing)
        )
        onFinished()
    }

    if (!visible || !animationsEnabled) return

    val t = progress.value

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.44f)
            val maxBurstRadius = size.minDimension * 0.44f
            val gravityPx = size.height * 0.36f

            // Expanding emerald & gold glow ring
            val ringProgress = (t / 0.72f).coerceIn(0f, 1f)
            if (ringProgress < 1f) {
                val ringEase = 1f - (1f - ringProgress) * (1f - ringProgress)
                val ringAlpha = (1f - ringProgress).coerceIn(0f, 1f)
                val outerRadius = 18.dp.toPx() + maxBurstRadius * 0.92f * ringEase
                val innerRadius = 10.dp.toPx() + maxBurstRadius * 0.65f * ringEase

                drawCircle(
                    color = MintAccent.copy(alpha = ringAlpha * 0.20f),
                    radius = outerRadius,
                    center = center
                )
                drawCircle(
                    color = MintAccent.copy(alpha = ringAlpha * 0.80f),
                    radius = outerRadius,
                    center = center,
                    style = Stroke(width = (4.dp.toPx() * (1f - ringProgress * 0.6f)).coerceAtLeast(1f))
                )
                drawCircle(
                    color = Color(0xFFFBBF24).copy(alpha = ringAlpha * 0.85f),
                    radius = innerRadius,
                    center = center,
                    style = Stroke(width = (2.5.dp.toPx() * (1f - ringProgress * 0.5f)).coerceAtLeast(1f))
                )
            }

            // 28 Confetti particles with gravity + smooth fade-out
            val fadeOutAlpha = if (t <= 0.62f) {
                1f
            } else {
                (1f - ((t - 0.62f) / 0.38f)).coerceIn(0f, 1f)
            }

            if (fadeOutAlpha > 0.01f) {
                // Slight deceleration on radial velocity for crisp burst feel
                val burstTravel = 1f - (1f - t) * (1f - t) * 0.55f
                particles.forEach { p ->
                    val dist = maxBurstRadius * p.speedFactor * burstTravel
                    val px = center.x + cos(p.angleRad) * dist
                    val py = center.y + sin(p.angleRad) * dist + 0.5f * gravityPx * t * t
                    val pSizePx = p.sizeDp.dp.toPx()
                    val particleColor = p.color.copy(alpha = fadeOutAlpha)

                    if (p.isRect) {
                        val angle = p.initialRotation + p.spinDegrees * t
                        rotate(degrees = angle, pivot = Offset(px, py)) {
                            drawRoundRect(
                                color = particleColor,
                                topLeft = Offset(px - pSizePx * 0.65f, py - pSizePx * 0.35f),
                                size = Size(pSizePx * 1.3f, pSizePx * 0.7f),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )
                        }
                    } else {
                        drawCircle(
                            color = particleColor,
                            radius = pSizePx * 0.52f,
                            center = Offset(px, py)
                        )
                    }
                }
            }
        }

        if (message.isNotBlank()) {
            val pillAlpha = when {
                t < 0.14f -> (t / 0.14f).coerceIn(0f, 1f)
                t > 0.80f -> ((1f - t) / 0.20f).coerceIn(0f, 1f)
                else -> 1f
            }
            val pillScale = 0.85f + 0.15f * (t / 0.18f).coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = ForestGreenPrimary.copy(alpha = 0.95f),
                border = BorderStroke(1.2.dp, Color(0xFFFBBF24).copy(alpha = 0.85f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = pillAlpha
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .padding(horizontal = 24.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = message,
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
