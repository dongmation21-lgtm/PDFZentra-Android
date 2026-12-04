package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private val SplashMidnightBg = Color(0xFF030A1C)
private val SplashDeepNavy = Color(0xFF061638)
private val SplashElectricBlue = Color(0xFF2563EB)
private val SplashElectricCyan = Color(0xFF38BDF8)
private val SplashIceBlue = Color(0xFF93C5FD)

private val SilverLight = Color(0xFFE2E8F0)
private val SilverMid = Color(0xFFCBD5E1)

// Smooth deceleration without fragile cubic solver iterations
private val CinematicEase = Easing { fraction ->
    val t = fraction.coerceIn(0f, 1f)
    val inv = 1f - t
    1f - inv * inv * inv
}

private val IrisEase = Easing { fraction ->
    val t = fraction.coerceIn(0f, 1f)
    if (t < 0.5f) {
        4f * t * t * t
    } else {
        val inv = -2f * t + 2f
        1f - (inv * inv * inv) / 2f
    }
}

private val BrandDisplayFont = FontFamily(
    Font(R.font.outfit, FontWeight.Bold)
)

private val TaglineBodyFont = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Medium)
)

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val currentOnFinished by rememberUpdatedState(onFinished)

    // 0.0 - 0.5s: Deep midnight studio backdrop & controlled core luminescence
    val studioAtmosphere = remember { Animatable(0.65f) }

    // 0.5 - 1.3s: Optical iris expansion + electric-blue rim gleam + metallic reflection across actual logo
    val irisProgress = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.88f) }
    val rimGleamProgress = remember { Animatable(0f) }
    val sheenProgress = remember { Animatable(-0.55f) }

    // 1.3 - 2.0s: Bold PDFZentra display reveal (PDF: metallic silver-white, Zentra: electric blue)
    val brandAlpha = remember { Animatable(0f) }
    val brandOffsetDp = remember { Animatable(18f) }
    val brandTracking = remember { Animatable(1.6f) }

    // 2.0 - 2.5s: Accent rule + exact "Fast and Powerful PDF." tagline + subtle floor reflection
    val dividerProgress = remember { Animatable(0f) }
    val taglineAlpha = remember { Animatable(0f) }
    val taglineOffsetDp = remember { Animatable(10f) }
    val reflectionAlpha = remember { Animatable(0f) }

    // 2.5 - 3.0s: Crisp hold & smooth depth-scaled transition into Home
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        coroutineScope {
            // 0.0s - 0.5s: Immediate dark midnight navy presence (never blank or white)
            launch {
                studioAtmosphere.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing)
                )
            }

            // 0.5s - 1.3s: Optical iris expansion reveal of the actual PDFZentra logo + rim gleam & sheen
            launch {
                delay(500)
                launch {
                    irisProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 760, easing = IrisEase)
                    )
                }
                launch {
                    logoScale.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 800, easing = CinematicEase)
                    )
                }
                launch {
                    rimGleamProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 820, easing = CinematicEase)
                    )
                }
                launch {
                    delay(220)
                    sheenProgress.animateTo(
                        targetValue = 1.55f,
                        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing)
                    )
                }
            }

            // 1.3s - 2.0s: Bold "PDFZentra" typography reveal
            launch {
                delay(1300)
                launch {
                    brandAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 520, easing = LinearOutSlowInEasing)
                    )
                }
                launch {
                    brandOffsetDp.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 640, easing = CinematicEase)
                    )
                }
                launch {
                    brandTracking.animateTo(
                        targetValue = -0.35f,
                        animationSpec = tween(durationMillis = 680, easing = CinematicEase)
                    )
                }
            }

            // 2.0s - 2.5s: Reveal "Fast and Powerful PDF." + subtle blue studio reflection
            launch {
                delay(1960)
                launch {
                    dividerProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    delay(60)
                    launch {
                        taglineAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 440, easing = LinearOutSlowInEasing)
                        )
                    }
                    launch {
                        taglineOffsetDp.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 460, easing = CinematicEase)
                        )
                    }
                    launch {
                        reflectionAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)
                        )
                    }
                }
            }

            // 2.5s - 3.0s: Hold full branding briefly, then smooth depth-scaled transition to Home
            launch {
                delay(2740)
                launch {
                    exitScale.animateTo(
                        targetValue = 1.035f,
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    exitAlpha.animateTo(
                        targetValue = 0.88f,
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    )
                }
            }
        }

        currentOnFinished()
    }

    val pdfMetallicBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color.White,
                SilverLight,
                SilverMid,
                Color.White
            )
        )
    }

    val zentraElectricBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                SplashIceBlue,
                SplashElectricCyan,
                SplashElectricBlue
            )
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashMidnightBg)
            .graphicsLayer {
                alpha = exitAlpha.value
                scaleX = exitScale.value
                scaleY = exitScale.value
            }
            .testTag("splash_root"),
        contentAlignment = Alignment.Center
    ) {
        val isCompactWidth = maxWidth < 360.dp
        val isLargeScreen = maxWidth >= 600.dp
        val logoSize = when {
            isLargeScreen -> 240.dp
            isCompactWidth -> 182.dp
            else -> 212.dp
        }
        val titleFontSize = when {
            isLargeScreen -> 52.sp
            isCompactWidth -> 40.sp
            else -> 46.sp
        }
        val taglineFontSize = when {
            isLargeScreen -> 18.sp
            isCompactWidth -> 15.sp
            else -> 16.sp
        }

        // Studio midnight vignette and restrained electric-blue depth behind the real emblem
        Canvas(modifier = Modifier.fillMaxSize()) {
            val atm = studioAtmosphere.value
            val iris = irisProgress.value
            val center = Offset(size.width * 0.5f, size.height * 0.43f)
            val maxDim = maxOf(size.width, size.height)

            // Deep navy studio radial gradient
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        SplashDeepNavy.copy(alpha = 0.88f * atm),
                        SplashMidnightBg.copy(alpha = 0.97f),
                        SplashMidnightBg
                    ),
                    center = center,
                    radius = maxDim * 0.56f
                ),
                radius = maxDim * 0.56f,
                center = center
            )

            // Restrained electric-blue studio halo centered strictly behind the logo
            val glowAlpha = 0.08f * atm + 0.22f * iris
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        SplashElectricCyan.copy(alpha = glowAlpha),
                        SplashElectricBlue.copy(alpha = glowAlpha * 0.5f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = logoSize.toPx() * 0.92f
                ),
                radius = logoSize.toPx() * 0.92f,
                center = center
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            // 0.5s - 1.3s: Actual PDFZentra launcher artwork framed via seamless radial edge blend
            RealLogoOpticalIrisStage(
                irisProgress = irisProgress.value,
                scale = logoScale.value,
                rimGleamProgress = rimGleamProgress.value,
                sheenProgress = sheenProgress.value,
                modifier = Modifier
                    .size(logoSize)
                    .testTag("splash_logo")
                    .semantics { contentDescription = "PDFZentra Logo" }
            )

            Spacer(modifier = Modifier.height(18.dp))

            // 1.3s - 2.0s: Bold, prominent PDFZentra display title
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            brush = pdfMetallicBrush,
                            fontWeight = FontWeight.ExtraBold
                        )
                    ) {
                        append("PDF")
                    }
                    withStyle(
                        SpanStyle(
                            brush = zentraElectricBrush,
                            fontWeight = FontWeight.ExtraBold
                        )
                    ) {
                        append("Zentra")
                    }
                },
                fontFamily = BrandDisplayFont,
                fontSize = titleFontSize,
                letterSpacing = brandTracking.value.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = brandAlpha.value
                        translationY = brandOffsetDp.value.dp.toPx()
                    }
                    .testTag("splash_brand_title")
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Crisp electric-blue hairline divider
            Box(
                modifier = Modifier
                    .width(124.dp)
                    .height(2.dp)
                    .graphicsLayer {
                        scaleX = dividerProgress.value
                        alpha = dividerProgress.value
                    }
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                SplashElectricBlue.copy(alpha = 0.85f),
                                SplashIceBlue,
                                SplashElectricBlue.copy(alpha = 0.85f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 2.0s - 2.5s: Exact tagline "Fast and Powerful PDF."
            Text(
                text = "Fast and Powerful PDF.",
                fontFamily = TaglineBodyFont,
                color = Color(0xFFF8FAFC),
                fontSize = taglineFontSize,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = taglineAlpha.value
                        translationY = taglineOffsetDp.value.dp.toPx()
                    }
                    .testTag("splash_tagline")
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Subtle electric-blue studio floor reflection beneath lockup
            Canvas(
                modifier = Modifier
                    .width(230.dp)
                    .height(24.dp)
                    .graphicsLayer { alpha = reflectionAlpha.value }
            ) {
                val rCenter = Offset(size.width * 0.5f, size.height * 0.45f)
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SplashElectricCyan.copy(alpha = 0.24f),
                            SplashElectricBlue.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = rCenter,
                        radius = size.width * 0.5f
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height)
                )
            }
        }
    }
}

@Composable
private fun RealLogoOpticalIrisStage(
    irisProgress: Float,
    scale: Float,
    rimGleamProgress: Float,
    sheenProgress: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        contentAlignment = Alignment.Center
    ) {
        // Real PDFZentra launcher artwork with seamless radial edge blend + optical iris aperture reveal
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    val iris = irisProgress.coerceIn(0f, 1f)
                    if (iris <= 0.001f) return@drawWithContent

                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val maxRadius = size.minDimension * 0.5f
                    val activeRadius = maxRadius * iris

                    val irisPath = Path().apply {
                        addOval(
                            Rect(
                                center = center,
                                radius = activeRadius
                            )
                        )
                    }

                    clipPath(irisPath) {
                        this@drawWithContent.drawContent()

                        // Diagonal metallic specular reflection sweeping across the revealed emblem
                        if (sheenProgress > -0.5f && sheenProgress < 1.5f) {
                            val band = size.width * 0.24f
                            val travel = sheenProgress * (size.width + size.height) - size.height * 0.35f
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.38f),
                                        SplashIceBlue.copy(alpha = 0.24f),
                                        Color.Transparent
                                    ),
                                    start = Offset(travel - band, 0f),
                                    end = Offset(travel + band, size.height)
                                ),
                                topLeft = Offset.Zero,
                                size = size,
                                blendMode = BlendMode.Screen
                            )
                        }
                    }

                    // Seamless radial edge blend: core artwork stays 100% crisp while outer edge melts into #030A1C
                    drawRect(
                        brush = Brush.radialGradient(
                            0.0f to Color.White,
                            0.60f to Color.White,
                            0.84f to Color.White.copy(alpha = 0.65f),
                            0.96f to Color.White.copy(alpha = 0.14f),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = maxRadius
                        ),
                        size = size,
                        blendMode = BlendMode.DstIn
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.pdfzentra_icon),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Restrained electric-blue rim gleam sweeping around the optical aperture perimeter
        Canvas(modifier = Modifier.fillMaxSize()) {
            val iris = irisProgress.coerceIn(0f, 1f)
            val rimT = rimGleamProgress.coerceIn(0f, 1f)
            if (iris <= 0.01f || rimT >= 1f) return@Canvas

            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val ringRadius = size.minDimension * 0.44f * (0.42f + 0.58f * iris)
            val gleamAlpha = sin(rimT * PI.toFloat()).coerceIn(0f, 1f)

            // Soft electric-blue optical aperture ring
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        SplashElectricBlue.copy(alpha = 0.35f * gleamAlpha),
                        SplashElectricCyan.copy(alpha = 0.85f * gleamAlpha),
                        Color.White.copy(alpha = 0.90f * gleamAlpha),
                        SplashElectricCyan.copy(alpha = 0.55f * gleamAlpha),
                        Color.Transparent
                    ),
                    center = center
                ),
                radius = ringRadius,
                center = center,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
