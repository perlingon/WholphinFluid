package com.github.damontecres.wholphin.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.request.transitionFactory
import com.github.damontecres.wholphin.ui.CrossFadeFactory
import com.github.damontecres.wholphin.ui.theme.Spacing
import kotlin.time.Duration.Companion.milliseconds

/**
 * The title logo in the bottom start corner, over a dark corner fade, as shown by the player while
 * paused with the controls hidden and by the screensaver. Place it with
 * `Modifier.align(Alignment.BottomStart)` in a box that covers the picture.
 *
 * The logo is fetched already resized by the server to the box's size in pixels, so it is drawn
 * about 1:1 instead of being shrunk on the device, which made thin edges look jagged. Any remaining
 * scaling is drawn with high quality filtering.
 */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun CornerLogo(
    logoUrl: String?,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    // The picture the logo is drawn over, when it is a picture (the screensaver). With it the logo
    // is inverted or given a shadow where its contrast needs it, as on cards (see LogoContrast).
    // Its bottom left corner is measured by [CornerLogo.measureBackdrop] on that picture's request
    backdropUrl: String? = null,
    onError: () -> Unit = {},
) {
    // Tuning values, kept local so Live Edit picks up changes.
    // The box the logo is fitted into (it keeps its own shape inside it)
    val normalMaxSize = DpSize(200.dp, 90.dp)
    // A wide logo, which the width would keep small, may be this much wider (as on cards, 60 %
    // of the width instead of 50 %)
    val wideMaxSize = DpSize(240.dp, 90.dp)
    // Distance from the start, end and bottom edges
    val insetStart = Spacing.xxl
    val insetEnd = Spacing.xxl
    val insetBottom = Spacing.xxl
    // The fade behind it: how far it reaches, and each stop as (distance from the corner 0..1, color)
    val fadeSize = DpSize(720.dp, 360.dp)
    val fadeColor = Color.Black
    val fadeStops =
        arrayOf(
            0f to fadeColor.copy(alpha = 0.6f),
            0.5f to fadeColor.copy(alpha = 0.3f),
            1f to Color.Transparent,
        )

    // Show/hide animation: the logo slides in from the corner while the fade behind it fades
    val showSpec = tween<Float>(350, easing = FastOutSlowInEasing)
    val hideSpec = tween<Float>(250, easing = FastOutLinearInEasing)
    val fadeAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) showSpec else hideSpec,
        label = "logoFade",
    )

    val density = LocalDensity.current
    // The logo's width to height, known once it has loaded; the box is wider for a wide logo
    var logoAspect by remember(logoUrl) { mutableStateOf<Float?>(null) }
    val wide = logoAspect?.let { it > normalMaxSize.width / normalMaxSize.height } == true
    val logoMaxSize = if (wide) wideMaxSize else normalMaxSize
    val sizedUrl =
        remember(logoUrl, wideMaxSize, density) {
            logoUrl?.let {
                val maxWidth = with(density) { wideMaxSize.width.roundToPx() }
                val maxHeight = with(density) { wideMaxSize.height.roundToPx() }
                val separator = if (it.contains('?')) '&' else '?'
                "$it${separator}maxWidth=$maxWidth&maxHeight=$maxHeight"
            }
        }

    // How the logo is read against the picture: the corner fade behind it takes this share off the
    // picture's brightness (a guess from the fade's strength)
    val cornerKey = backdropUrl?.let { CornerLogo.cornerKey(it) }
    val tone = sizedUrl?.let(LogoContrast::get)
    // With no picture to measure (the paused player) the dark corner fade is what's behind the logo,
    // so a dark one colour logo is shown in its light version
    val level =
        if (cornerKey == null) {
            0f
        } else {
            LogoContrast.cornerLevel(cornerKey)?.times(1f - FADE_DARKENING)
        }
    val filter = LogoContrast.filterFor(tone, level)
    val needsShadow = filter == null && LogoContrast.needsShadow(tone, cornerKey, FADE_DARKENING)

    Box(modifier = modifier) {
        CornerFade(
            stops = fadeStops,
            fromEnd = false,
            fromBottom = true,
            modifier =
                Modifier
                    .size(fadeSize)
                    .align(Alignment.BottomStart)
                    .graphicsLayer { alpha = fadeAlpha },
        )
        SlideFadeVisibility(
            visible = visible,
            slideX = -0.5f,
            slideY = 0.5f,
            showSpec = showSpec,
            hideSpec = hideSpec,
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            val context = LocalContext.current
            val request =
                remember(sizedUrl) {
                    ImageRequest
                        .Builder(context)
                        .data(sizedUrl)
                        .transitionFactory(CrossFadeFactory(750.milliseconds))
                        .apply { if (sizedUrl != null) transformations(LogoToneTransformation(sizedUrl)) }
                        .build()
                }
            val logoModifier =
                Modifier
                    .padding(start = insetStart, end = insetEnd, bottom = insetBottom)
                    .size(logoMaxSize)
                    .graphicsLayer { if (logoAspect == null) alpha = 0f }
            // A soft dark shadow, only where the logo is too close in brightness to the picture
            if (needsShadow) {
                val shadowOffsetPx = with(density) { 1.5.dp.toPx() }
                val shadowBlurPx = with(density) { 6.dp.toPx() }
                repeat(3) {
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        alignment = Alignment.BottomStart,
                        filterQuality = FilterQuality.High,
                        colorFilter = ColorFilter.tint(Color.Black, BlendMode.SrcIn),
                        modifier =
                            logoModifier.graphicsLayer {
                                alpha = 0.7f
                                translationY = shadowOffsetPx
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    renderEffect = BlurEffect(shadowBlurPx, shadowBlurPx, TileMode.Decal)
                                }
                            },
                    )
                }
            }
            AsyncImage(
                model = request,
                contentDescription = "Logo",
                alignment = Alignment.BottomStart,
                filterQuality = FilterQuality.High,
                colorFilter = filter,
                onError = { onError() },
                onSuccess = {
                    val image = it.result.image
                    if (image.width > 0 && image.height > 0) logoAspect = image.width.toFloat() / image.height
                },
                modifier = logoModifier,
            )
        }
    }
}

// How much of the picture's brightness the corner fade behind the logo takes off, on average
private const val FADE_DARKENING = 0.5f

object CornerLogo {
    // Where the logo sits on the full screen picture: left, top, right, bottom as shares of it
    private val LOGO_AREA = listOf(0f, 0.8f, 0.3f, 1f)

    fun cornerKey(backdropUrl: String) = "corner|$backdropUrl"

    /** The transformation that measures the logo's corner of the picture at [backdropUrl] */
    fun measureBackdrop(backdropUrl: String) = CornerLightTransformation(backdropUrl, cornerKey(backdropUrl), LOGO_AREA)

    /** Measures the logo's corner of [screen], a small version of all that is shown, stored for [backdropUrl] */
    fun measureScreen(
        backdropUrl: String,
        screen: Bitmap,
    ) = LogoContrast.putCorner(cornerKey(backdropUrl), screen, LOGO_AREA)
}

/**
 * A soft elliptical fade from a corner, filling its size
 *
 * @param fromEnd true for an end corner, false for a start corner
 * @param fromBottom true for a bottom corner, false for a top corner
 */
@Composable
fun CornerFade(
    stops: Array<Pair<Float, Color>>,
    fromEnd: Boolean,
    modifier: Modifier = Modifier,
    fromBottom: Boolean = false,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val atRight = fromEnd != rtl
    Box(
        modifier =
            modifier.drawBehind {
                val corner = Offset(if (atRight) size.width else 0f, if (fromBottom) size.height else 0f)
                val radius = size.width
                // Draw a circle around the corner, squashed to the box's height
                scale(scaleX = 1f, scaleY = size.height / size.width, pivot = corner) {
                    drawCircle(
                        brush = Brush.radialGradient(*stops, center = corner, radius = radius),
                        radius = radius,
                        center = corner,
                    )
                }
            },
    )
}
