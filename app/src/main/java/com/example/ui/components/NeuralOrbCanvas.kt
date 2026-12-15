package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.OrbState
import com.example.data.OrbStyle
import com.example.ui.theme.LocalUltronAccent
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusDanger
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private data class SphereParticle(
    val theta: Float,
    val phi: Float,
    val sizeWeight: Float,
    val phaseOffset: Float
)

/**
 * OpenUltron signature live Neural Orb centerpiece:
 * - NEURAL mode: 168 3D-projected Fibonacci dust particles that ripple acoustically when listening,
 *   fold inward tightly while thinking, spin dual gyroscopic rings while executing a tool,
 *   pulse an amber hexagonal shield during Approval Gate, and bloom harmonically while speaking.
 * - CLASSIC mode: Interwoven orbital energy filaments with glowing holographic core.
 */
@Composable
fun NeuralOrbCanvas(
    orbState: OrbState,
    orbStyle: OrbStyle,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 204.dp
) {
    val accent = LocalUltronAccent.current
    val activeColor = when (orbState) {
        OrbState.APPROVAL_PENDING -> StatusAmber
        OrbState.ERROR -> StatusDanger
        else -> accent.primary
    }
    val secondaryColor = when (orbState) {
        OrbState.APPROVAL_PENDING -> Color(0xFFFFDE7A)
        OrbState.ERROR -> Color(0xFFFF8A80)
        else -> accent.secondary
    }

    val smoothRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "orb_rms"
    )

    val contractionTarget = when (orbState) {
        OrbState.THINKING -> 0.78f
        OrbState.TOOL_CALL -> 0.86f
        OrbState.LISTENING -> 1.04f + smoothRms * 0.14f
        OrbState.SPEAKING -> 1.02f
        OrbState.APPROVAL_PENDING -> 0.92f
        OrbState.ERROR -> 0.96f
        OrbState.IDLE -> 1.0f
    }
    val orbScale by animateFloatAsState(
        targetValue = contractionTarget,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 180f),
        label = "orb_scale"
    )

    val infinite = rememberInfiniteTransition(label = "ultron_orb_motion")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_phase"
    )
    val fastSpin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_fast_spin"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val particles = remember {
        val count = 168
        val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
        List(count) { i ->
            val y = 1f - (i.toFloat() / (count - 1)) * 2f
            val phi = acos(y.coerceIn(-1f, 1f))
            val theta = goldenAngle * i
            val weight = 0.6f + ((i * 37) % 100) / 100f * 1.1f
            val offset = ((i * 53) % 360) * (PI.toFloat() / 180f)
            SphereParticle(theta, phi, weight, offset)
        }
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .testTag("ultron_neural_orb")
            .semantics {
                contentDescription = "OpenUltron Neural Orb, status ${orbState.label}. Tap to toggle voice."
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = size / 2, color = activeColor),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = (this.size.minDimension * 0.31f) * orbScale

            // 1. Atmospheric outer core bloom
            val bloomRadius = this.size.minDimension * (0.48f + pulse * 0.04f + smoothRms * 0.05f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeColor.copy(alpha = if (orbState == OrbState.IDLE) 0.22f else 0.38f),
                        activeColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = bloomRadius
                ),
                radius = bloomRadius,
                center = center
            )

            // 2. Subtle HUD calibration ticks around outer perimeter
            drawHudTicks(center, this.size.minDimension * 0.44f, activeColor, phase * 0.35f)

            // 3. State-specific orbital geometry (dual tool rings, speech waves, approval hex)
            when (orbState) {
                OrbState.TOOL_CALL -> {
                    drawGyroRing(center, baseRadius * 1.38f, 0.42f, fastSpin, activeColor, 2.2f)
                    drawGyroRing(center, baseRadius * 1.24f, 0.56f, -fastSpin * 1.3f, secondaryColor, 1.8f)
                }
                OrbState.LISTENING -> {
                    val rippleR = baseRadius * (1.16f + smoothRms * 0.28f + pulse * 0.08f)
                    drawCircle(
                        color = activeColor.copy(alpha = 0.35f + smoothRms * 0.35f),
                        radius = rippleR,
                        center = center,
                        style = Stroke(width = 2.2f + smoothRms * 2.5f)
                    )
                    drawCircle(
                        color = secondaryColor.copy(alpha = 0.18f),
                        radius = rippleR * 1.14f,
                        center = center,
                        style = Stroke(width = 1.2f)
                    )
                }
                OrbState.SPEAKING -> {
                    for (wave in 0..2) {
                        val waveProgress = ((pulse + wave * 0.33f) % 1f)
                        val waveRadius = baseRadius * (1.06f + waveProgress * 0.42f)
                        drawCircle(
                            color = secondaryColor.copy(alpha = (1f - waveProgress) * 0.42f),
                            radius = waveRadius,
                            center = center,
                            style = Stroke(width = 2.0f)
                        )
                    }
                }
                OrbState.APPROVAL_PENDING -> {
                    drawApprovalShieldHex(center, baseRadius * 1.36f, activeColor, pulse)
                }
                OrbState.ERROR -> {
                    drawCircle(
                        color = StatusDanger.copy(alpha = 0.45f + pulse * 0.35f),
                        radius = baseRadius * 1.30f,
                        center = center,
                        style = Stroke(width = 2.8f)
                    )
                }
                else -> Unit
            }

            // 4. Core visualization: Neural Particle Dust Cloud vs Classic Filament Sphere
            when (orbStyle) {
                OrbStyle.NEURAL -> drawNeuralParticles(
                    center = center,
                    radius = baseRadius,
                    particles = particles,
                    orbState = orbState,
                    phase = phase,
                    fastSpin = fastSpin,
                    pulse = pulse,
                    rms = smoothRms,
                    primaryColor = activeColor,
                    secondaryColor = secondaryColor
                )
                OrbStyle.CLASSIC -> drawClassicFilaments(
                    center = center,
                    radius = baseRadius,
                    orbState = orbState,
                    phase = phase,
                    fastSpin = fastSpin,
                    pulse = pulse,
                    rms = smoothRms,
                    primaryColor = activeColor,
                    secondaryColor = secondaryColor
                )
            }

            // 5. Inner hot singularity nucleus
            val nucleusRadius = baseRadius * (0.28f + pulse * 0.05f + smoothRms * 0.06f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        secondaryColor.copy(alpha = 0.72f),
                        activeColor.copy(alpha = 0.0f)
                    ),
                    center = center,
                    radius = nucleusRadius
                ),
                radius = nucleusRadius,
                center = center
            )
        }
    }
}

private fun DrawScope.drawNeuralParticles(
    center: Offset,
    radius: Float,
    particles: List<SphereParticle>,
    orbState: OrbState,
    phase: Float,
    fastSpin: Float,
    pulse: Float,
    rms: Float,
    primaryColor: Color,
    secondaryColor: Color
) {
    val rotY = when (orbState) {
        OrbState.THINKING -> fastSpin * 1.35f
        OrbState.TOOL_CALL -> fastSpin * 0.95f
        OrbState.SPEAKING -> phase * 1.4f
        else -> phase
    }
    val rotX = sin(phase * 0.7f) * 0.45f

    for (p in particles) {
        val waveMod = when (orbState) {
            OrbState.LISTENING -> 1f + sin(p.phi * 5f + fastSpin * 2f) * (0.08f + rms * 0.22f)
            OrbState.THINKING -> 0.88f + cos(p.theta * 3f - fastSpin * 2f) * 0.16f
            OrbState.SPEAKING -> 1f + sin(p.phi * 4f - fastSpin * 2.5f) * (0.12f + pulse * 0.12f)
            OrbState.ERROR -> 1f + sin(p.phaseOffset + fastSpin * 5f) * 0.14f
            else -> 1f + sin(p.phaseOffset + phase) * 0.05f
        }

        val r = radius * waveMod
        val x0 = r * sin(p.phi) * cos(p.theta + rotY)
        val y0 = r * cos(p.phi)
        val z0 = r * sin(p.phi) * sin(p.theta + rotY)

        // Tilt around X axis
        val y1 = y0 * cos(rotX) - z0 * sin(rotX)
        val z1 = y0 * sin(rotX) + z0 * cos(rotX)

        val depthNorm = ((z1 / (radius * 1.35f)) + 1f) * 0.5f // 0 (back) .. 1 (front)
        val perspective = 0.76f + depthNorm * 0.36f
        val px = center.x + x0 * perspective
        val py = center.y + y1 * perspective

        val alpha = (0.18f + depthNorm * 0.80f).coerceIn(0.15f, 0.98f)
        val dotRadius = (1.5f + p.sizeWeight * 1.7f) * perspective
        val dotColor = if (depthNorm > 0.68f) secondaryColor else primaryColor

        drawCircle(
            color = dotColor.copy(alpha = alpha),
            radius = dotRadius,
            center = Offset(px, py)
        )
    }
}

private fun DrawScope.drawClassicFilaments(
    center: Offset,
    radius: Float,
    orbState: OrbState,
    phase: Float,
    fastSpin: Float,
    pulse: Float,
    rms: Float,
    primaryColor: Color,
    secondaryColor: Color
) {
    val speed = if (orbState == OrbState.THINKING || orbState == OrbState.TOOL_CALL) fastSpin else phase
    val rings = 6
    for (i in 0 until rings) {
        val tilt = (i.toFloat() / rings) * PI.toFloat() + speed * 0.4f
        val squeeze = 0.28f + 0.68f * kotlin.math.abs(sin(tilt))
        val ringR = radius * (0.94f + sin(speed + i) * (0.04f + rms * 0.12f))
        val color = if (i % 2 == 0) primaryColor else secondaryColor
        drawGyroRing(
            center = center,
            radius = ringR,
            eccentricity = squeeze,
            angleRad = tilt,
            color = color.copy(alpha = 0.55f + pulse * 0.25f),
            strokeWidth = 2.0f
        )
    }
    drawCircle(
        color = primaryColor.copy(alpha = 0.30f),
        radius = radius * 0.96f,
        center = center,
        style = Stroke(width = 1.6f)
    )
}

private fun DrawScope.drawGyroRing(
    center: Offset,
    radius: Float,
    eccentricity: Float,
    angleRad: Float,
    color: Color,
    strokeWidth: Float
) {
    val path = Path()
    val steps = 48
    val cosA = cos(angleRad)
    val sinA = sin(angleRad)
    for (i in 0..steps) {
        val t = (i.toFloat() / steps) * (2.0 * PI).toFloat()
        val ex = cos(t) * radius
        val ey = sin(t) * radius * eccentricity
        val rx = ex * cosA - ey * sinA
        val ry = ex * sinA + ey * cosA
        val x = center.x + rx
        val y = center.y + ry
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawApprovalShieldHex(
    center: Offset,
    radius: Float,
    color: Color,
    pulse: Float
) {
    val path = Path()
    for (i in 0 until 6) {
        val angle = ((60 * i - 30) * PI / 180.0).toFloat()
        val x = center.x + radius * cos(angle)
        val y = center.y + radius * sin(angle)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(
        path = path,
        color = color.copy(alpha = 0.45f + pulse * 0.35f),
        style = Stroke(width = 2.6f)
    )
}

private fun DrawScope.drawHudTicks(
    center: Offset,
    radius: Float,
    color: Color,
    rotation: Float
) {
    val tickCount = 24
    for (i in 0 until tickCount) {
        val angle = rotation + (i.toFloat() / tickCount) * (2.0 * PI).toFloat()
        val isMajor = i % 6 == 0
        val inner = radius - if (isMajor) 8f else 4f
        val start = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner)
        val end = Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
        drawLine(
            color = color.copy(alpha = if (isMajor) 0.45f else 0.18f),
            start = start,
            end = end,
            strokeWidth = if (isMajor) 2f else 1.1f,
            cap = StrokeCap.Round
        )
    }
}
