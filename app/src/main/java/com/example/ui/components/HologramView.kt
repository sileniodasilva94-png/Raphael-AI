package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.ui.theme.HoloAmber
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloEmerald
import com.example.ui.theme.HoloSapphire
import com.example.ui.theme.HoloViolet
import com.example.voice.HologramPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HologramView(
    phase: HologramPhase,
    audioLevel: Float,
    modifier: Modifier = Modifier,
    onTapCore: () -> Unit = {}
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "raphael_hologram")

    val rotationSlow by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing)
        ),
        label = "rot_slow"
    )
    val rotationFast by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing)
        ),
        label = "rot_fast"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.10f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing)
        ),
        label = "wave"
    )

    val phaseColor = when (phase) {
        HologramPhase.IDLE -> primaryAccent
        HologramPhase.LISTENING -> HoloEmerald
        HologramPhase.PROCESSING -> HoloViolet
        HologramPhase.SPEAKING -> primaryAccent
        HologramPhase.SUSPENDED -> HoloAmber
    }
    val secondaryColor = when (phase) {
        HologramPhase.SUSPENDED -> HoloCrimson
        HologramPhase.PROCESSING -> primaryAccent
        else -> HoloSapphire
    }

    val speedFactor = when (phase) {
        HologramPhase.IDLE -> 1f
        HologramPhase.LISTENING -> 1.45f
        HologramPhase.PROCESSING -> 2.6f
        HologramPhase.SPEAKING -> 1.9f
        HologramPhase.SUSPENDED -> 0.35f
    }

    val statusDesc = when (phase) {
        HologramPhase.IDLE -> "Núcleo holográfico em espera. Toque para falar."
        HologramPhase.LISTENING -> "Núcleo holográfico a escutar. Toque para pausar."
        HologramPhase.PROCESSING -> "Núcleo holográfico a processar instrução."
        HologramPhase.SPEAKING -> "Núcleo holográfico a falar. Toque para interromper."
        HologramPhase.SUSPENDED -> "Escuta suspensa pelo sistema. Toque para reativar."
    }

    Box(
        modifier = modifier
            .semantics { contentDescription = statusDesc }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
                role = Role.Button,
                onClick = onTapCore
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val reactiveBoost = when (phase) {
                HologramPhase.LISTENING -> audioLevel * 0.24f
                HologramPhase.SPEAKING -> (0.12f + 0.14f * kotlin.math.abs(sin(wavePhase * 2f)))
                HologramPhase.PROCESSING -> 0.10f
                else -> 0f
            }
            val baseRadius = minDim * 0.24f * (pulse * 0.5f + 0.5f + reactiveBoost)

            // 1. Deep volumetric halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        phaseColor.copy(alpha = 0.38f),
                        secondaryColor.copy(alpha = 0.15f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.48f
                ),
                radius = minDim * 0.48f,
                center = center
            )

            // 2. Expanding sonar / vocal ripples during LISTENING or SPEAKING
            if (phase == HologramPhase.LISTENING || phase == HologramPhase.SPEAKING) {
                for (i in 0..2) {
                    val progress = ((wavePhase / (2f * PI).toFloat()) + i / 3f) % 1f
                    val ringRadius = baseRadius + progress * (minDim * 0.23f)
                    val alpha = (1f - progress) * (if (phase == HologramPhase.SPEAKING) 0.55f else 0.42f + audioLevel * 0.35f)
                    drawCircle(
                        color = phaseColor.copy(alpha = alpha.coerceIn(0f, 0.8f)),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = (3.5f - progress * 2.2f).coerceAtLeast(1f))
                    )
                }
            }

            // 3. Outer dashed HUD telemetry ring
            rotate(degrees = rotationSlow * speedFactor, pivot = center) {
                drawCircle(
                    color = phaseColor.copy(alpha = 0.45f),
                    radius = minDim * 0.41f,
                    center = center,
                    style = Stroke(
                        width = 2.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f, 6f, 12f), 0f)
                    )
                )
            }

            // 4. 3D-tilted gyroscopic orbital ellipses
            val orbitRadius = minDim * 0.36f
            drawTiltedOrbit(
                center = center,
                rx = orbitRadius,
                ry = orbitRadius * 0.42f,
                tiltDeg = (rotationSlow * speedFactor) % 360f,
                color = phaseColor.copy(alpha = 0.72f),
                strokeWidth = 2.8f
            )
            drawTiltedOrbit(
                center = center,
                rx = orbitRadius * 0.94f,
                ry = orbitRadius * 0.38f,
                tiltDeg = (rotationFast * speedFactor + 60f) % 360f,
                color = secondaryColor.copy(alpha = 0.65f),
                strokeWidth = 2.4f
            )
            drawTiltedOrbit(
                center = center,
                rx = orbitRadius * 0.86f,
                ry = orbitRadius * 0.52f,
                tiltDeg = (rotationSlow * 0.7f * speedFactor + 125f) % 360f,
                color = Color.White.copy(alpha = 0.35f),
                strokeWidth = 1.6f
            )

            // 5. Spherical 3D wireframe latitude/longitude arcs inside core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        phaseColor.copy(alpha = 0.85f),
                        secondaryColor.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - baseRadius * 0.22f, center.y - baseRadius * 0.22f),
                    radius = baseRadius * 1.15f
                ),
                radius = baseRadius,
                center = center
            )

            // Meridians giving 3D sphere illusion
            for (m in 0..2) {
                val angle = (rotationSlow * 0.5f + m * 60f) % 180f
                val squeeze = cos(Math.toRadians(angle.toDouble())).toFloat()
                drawOval(
                    color = Color.White.copy(alpha = 0.28f),
                    topLeft = Offset(center.x - baseRadius * kotlin.math.abs(squeeze), center.y - baseRadius),
                    size = Size(baseRadius * 2f * kotlin.math.abs(squeeze).coerceAtLeast(0.08f), baseRadius * 2f),
                    style = Stroke(width = 1.4f)
                )
            }
            drawOval(
                color = Color.White.copy(alpha = 0.30f),
                topLeft = Offset(center.x - baseRadius, center.y - baseRadius * 0.32f),
                size = Size(baseRadius * 2f, baseRadius * 0.64f),
                style = Stroke(width = 1.4f)
            )

            // 6. Luminous orbiting particles
            val particleCount = if (phase == HologramPhase.PROCESSING) 18 else 12
            for (i in 0 until particleCount) {
                val theta = Math.toRadians((rotationSlow * speedFactor + i * (360.0 / particleCount)))
                val orbitDist = minDim * (0.31f + (i % 3) * 0.055f)
                val px = center.x + (cos(theta) * orbitDist).toFloat()
                val py = center.y + (sin(theta) * orbitDist * (0.65f + (i % 2) * 0.35f)).toFloat()
                val dotRadius = if (i % 3 == 0) 4.8f else 2.8f
                drawCircle(
                    color = if (i % 2 == 0) phaseColor else Color.White.copy(alpha = 0.85f),
                    radius = dotRadius,
                    center = Offset(px, py)
                )
            }
        }
    }
}

private fun DrawScope.drawTiltedOrbit(
    center: Offset,
    rx: Float,
    ry: Float,
    tiltDeg: Float,
    color: Color,
    strokeWidth: Float
) {
    rotate(degrees = tiltDeg, pivot = center) {
        drawOval(
            color = color,
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = strokeWidth)
        )
    }
}
