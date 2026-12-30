package com.example.paintmusic.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paintmusic.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private val DarkCanvas = Color(0xFF0A0B14)
private val LightCanvas = Color(0xFFF5F6FB)
private val DarkGlassSurface = Color(0xFF141628)
private val LightGlassSurface = Color(0xFFFFFFFF)
private val ElectricViolet = Color(0xFF8B5CF6)
private val NeonMagenta = Color(0xFFEC4899)
private val SonicCyan = Color(0xFF22D3EE)
private val WarmAmber = Color(0xFFF59E0B)
private val DarkTextPrimary = Color(0xFFF8FAFC)
private val LightTextPrimary = Color(0xFF0F172A)
private val DarkTextSecondary = Color(0xFF94A3B8)
private val LightTextSecondary = Color(0xFF475569)

@Composable
fun PaintMusicSplashScreen(
    onSplashFinished: () -> Unit,
    modifier: Modifier = Modifier,
    durationMillis: Long = 2200L,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    val canvasColor = if (darkTheme) DarkCanvas else LightCanvas
    val badgeInnerStart = if (darkTheme) Color(0xFF1D203A) else Color(0xFFFFFFFF)
    val badgeInnerEnd = if (darkTheme) DarkGlassSurface else Color(0xFFEEF0FA)
    val textPrimary = if (darkTheme) DarkTextPrimary else LightTextPrimary
    val textSecondary = if (darkTheme) DarkTextSecondary else LightTextSecondary
    val trackBg = if (darkTheme) Color.White.copy(alpha = 0.10f) else Color(0xFF0F172A).copy(alpha = 0.12f)
    val logoScale = remember { Animatable(0.82f) }
    val logoAlpha = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleOffsetY = remember { Animatable(28f) }
    val taglineAlpha = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_infinite")

    val haloRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "halo_rotation",
    )

    val ambientPulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ambient_pulse",
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )

    val rippleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripple_progress",
    )

    LaunchedEffect(Unit) {
        launch {
            logoAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
        launch {
            delay(200)
            launch {
                titleAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                )
            }
            launch {
                titleOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                )
            }
        }
        launch {
            delay(420)
            taglineAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            )
        }
        launch {
            delay(180)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = (durationMillis - 300L).coerceAtLeast(600L).toInt(),
                    easing = FastOutSlowInEasing,
                ),
            )
        }

        delay(durationMillis)
        onSplashFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasColor),
    ) {
        // Ambient aurora glow background
        AuroraBackground(
            pulse = ambientPulse,
            darkTheme = darkTheme,
            modifier = Modifier.fillMaxSize(),
        )

        // Centered brand emblem & typography
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(modifier = Modifier.weight(1f))

            // Animated Emblem with sonic ripples & rotating neon halo
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(210.dp)
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                        alpha = logoAlpha.value
                    },
            ) {
                SonicHaloCanvas(
                    haloRotation = haloRotation,
                    rippleProgress = rippleProgress,
                    modifier = Modifier.fillMaxSize(),
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(116.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    badgeInnerStart,
                                    badgeInnerEnd,
                                ),
                            ),
                        ),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_splash_logo),
                        contentDescription = "PaintMusic logo",
                        modifier = Modifier.size(112.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            // Brand Title with gradient accent
            val brandTitle = remember(textPrimary) {
                buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = textPrimary,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                    ) {
                        append("Paint")
                    }
                    withStyle(
                        SpanStyle(
                            brush = Brush.linearGradient(
                                colors = listOf(ElectricViolet, NeonMagenta, SonicCyan),
                            ),
                            fontWeight = FontWeight.ExtraBold,
                        ),
                    ) {
                        append("Music")
                    }
                }
            }

            Text(
                text = brandTitle,
                fontSize = 36.sp,
                letterSpacing = (-0.8).sp,
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha.value
                    translationY = titleOffsetY.value
                },
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "PINTA TU SONIDO",
                color = textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 3.8.sp,
                modifier = Modifier.alpha(taglineAlpha.value),
            )

            Spacer(modifier = Modifier.weight(1f))

            // Bottom animated sonic equalizer & sleek progress indicator
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(bottom = 36.dp)
                    .alpha(taglineAlpha.value),
            ) {
                SonicEqualizerBars(
                    phase = wavePhase,
                    modifier = Modifier.height(28.dp),
                )

                Spacer(modifier = Modifier.height(18.dp))

                GlowingProgressTrack(
                    progress = progress.value,
                    trackBackground = trackBg,
                    modifier = Modifier
                        .width(148.dp)
                        .height(3.5.dp),
                )
            }
        }
    }
}

@Composable
private fun AuroraBackground(
    pulse: Float,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val alphaScale = if (darkTheme) 1f else 0.72f
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height

        // Top-left electric violet aurora orb
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    ElectricViolet.copy(alpha = 0.24f * alphaScale),
                    ElectricViolet.copy(alpha = 0.06f * alphaScale),
                    Color.Transparent,
                ),
                center = Offset(width * 0.2f, height * 0.22f),
                radius = width * 0.68f * pulse,
            ),
            radius = width * 0.68f * pulse,
            center = Offset(width * 0.2f, height * 0.22f),
        )

        // Center-right magenta glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    NeonMagenta.copy(alpha = 0.18f * alphaScale),
                    NeonMagenta.copy(alpha = 0.04f * alphaScale),
                    Color.Transparent,
                ),
                center = Offset(width * 0.85f, height * 0.48f),
                radius = width * 0.55f * (2f - pulse),
            ),
            radius = width * 0.55f * (2f - pulse),
            center = Offset(width * 0.85f, height * 0.48f),
        )

        // Bottom-left sonic cyan glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    SonicCyan.copy(alpha = 0.16f * alphaScale),
                    SonicCyan.copy(alpha = 0.03f * alphaScale),
                    Color.Transparent,
                ),
                center = Offset(width * 0.25f, height * 0.82f),
                radius = width * 0.58f * pulse,
            ),
            radius = width * 0.58f * pulse,
            center = Offset(width * 0.25f, height * 0.82f),
        )
    }
}

@Composable
private fun SonicHaloCanvas(
    haloRotation: Float,
    rippleProgress: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.30f

        // Two staggered expanding sonic ripple rings
        for (i in 0..1) {
            val phase = (rippleProgress + i * 0.5f) % 1f
            val rippleRadius = baseRadius + (size.minDimension * 0.19f * phase)
            val rippleAlpha = (1f - phase) * 0.32f
            drawCircle(
                color = if (i == 0) SonicCyan.copy(alpha = rippleAlpha) else NeonMagenta.copy(alpha = rippleAlpha),
                radius = rippleRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }

        // Rotating luminous sweep-gradient ring around the badge
        rotate(degrees = haloRotation, pivot = center) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        ElectricViolet,
                        NeonMagenta,
                        WarmAmber.copy(alpha = 0.85f),
                        SonicCyan,
                        ElectricViolet,
                    ),
                    center = center,
                ),
                radius = baseRadius + 4.dp.toPx(),
                center = center,
                style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                ),
            )
        }
    }
}

@Composable
private fun SonicEqualizerBars(
    phase: Float,
    modifier: Modifier = Modifier,
) {
    val barCount = 7
    val barColors = remember {
        listOf(
            SonicCyan,
            Color(0xFF38BDF8),
            ElectricViolet,
            NeonMagenta,
            ElectricViolet,
            Color(0xFF38BDF8),
            SonicCyan,
        )
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (index in 0 until barCount) {
            val normalizedWave = (sin(phase + index * 0.72f) + 1f) / 2f
            val centerWeight = 1f - (kotlin.math.abs(index - (barCount - 1) / 2f) / 4.2f)
            val barHeightFraction = (0.28f + 0.72f * normalizedWave * centerWeight).coerceIn(0.24f, 1f)

            Canvas(
                modifier = Modifier
                    .width(4.dp)
                    .height(26.dp),
            ) {
                val barHeight = size.height * barHeightFraction
                val topY = (size.height - barHeight) / 2f
                drawRoundRect(
                    color = barColors[index].copy(alpha = 0.88f),
                    topLeft = Offset(0f, topY),
                    size = Size(size.width, barHeight),
                    cornerRadius = CornerRadius(size.width / 2f, size.width / 2f),
                )
            }
        }
    }
}

@Composable
private fun GlowingProgressTrack(
    progress: Float,
    trackBackground: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier.clip(RoundedCornerShape(50)),
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)

        // Subtle track background
        drawRoundRect(
            color = trackBackground,
            cornerRadius = radius,
        )

        // Active gradient fill
        if (clamped > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(ElectricViolet, NeonMagenta, SonicCyan),
                ),
                size = Size(size.width * clamped, size.height),
                cornerRadius = radius,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0B14)
@Composable
private fun PaintMusicSplashScreenDarkPreview() {
    PaintMusicSplashScreen(onSplashFinished = {}, darkTheme = true)
}

@Preview(showBackground = true, backgroundColor = 0xFFF5F6FB)
@Composable
private fun PaintMusicSplashScreenLightPreview() {
    PaintMusicSplashScreen(onSplashFinished = {}, darkTheme = false)
}
