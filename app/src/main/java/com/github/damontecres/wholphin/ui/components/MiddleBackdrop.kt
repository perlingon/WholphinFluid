package com.github.damontecres.wholphin.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.MaterialTheme
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import com.github.damontecres.wholphin.services.BackdropLayer
import com.github.damontecres.wholphin.services.BackdropMask
import com.github.damontecres.wholphin.services.ExtractedColors
import com.github.damontecres.wholphin.ui.nav.drawGlowBackground
import com.github.damontecres.wholphin.ui.nav.drawServerLayers
import com.github.damontecres.wholphin.ui.nav.glowColor
import com.github.damontecres.wholphin.ui.nav.loadServerLayers
import com.github.damontecres.wholphin.ui.theme.LocalFluidTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.roundToInt
import kotlin.time.Duration
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas

private const val PICTURE_ASPECT = 16f / 9f

/**
 * A backdrop for the middle of a screen that is wider than it: the server's finished picture, faded
 * at both sides, and what is drawn behind it. Used by the screensaver
 */
data class MiddleBackdrop(
    val mask: BackdropMask,
    val url: String,
    val picture: ImageBitmap,
    val layers: List<Pair<ImageBitmap, BackdropLayer>>,
    val colors: ExtractedColors,
) {
    companion object {
        /** Loads all the pictures; null if any of them is missing */
        suspend fun load(
            context: Context,
            mask: BackdropMask,
            colors: ExtractedColors?,
        ): MiddleBackdrop? =
            try {
                // As tall as the screen
                val url = mask.imageUrl((context.resources.displayMetrics.heightPixels * PICTURE_ASPECT).roundToInt())
                val request =
                    ImageRequest
                        .Builder(context)
                        .data(url)
                        // It is also drawn into a small version of the screen, see rememberMiddleScene
                        .allowHardware(false)
                        .bitmapConfig(Bitmap.Config.ARGB_8888)
                        .build()
                val picture = (context.imageLoader.execute(request) as? SuccessResult)?.image
                val layers = picture?.let { loadServerLayers(context, mask) }
                if (picture == null || layers == null) {
                    null
                } else {
                    MiddleBackdrop(
                        mask = mask,
                        url = url,
                        picture =
                            picture
                                .asDrawable(context.resources)
                                .toBitmap(config = Bitmap.Config.ARGB_8888)
                                .asImageBitmap(),
                        layers = layers,
                        colors = colors ?: ExtractedColors.DEFAULT,
                    )
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Could not load the backdrop for the middle of the screen")
                null
            }
    }
}

/**
 * Where the left edge of the picture goes, as a share of the screen's width.
 *
 * The server's [offset] is meant for a 21:9 screen, where it knows how much room there is beside the
 * picture. On a screen with less room the picture moves less, by as much
 *
 * @param pictureWidth the picture's width as a share of the screen's
 */
internal fun middlePictureLeft(
    offset: Float,
    pictureWidth: Float,
): Float {
    val room = 1f / pictureWidth - 1f
    val usualRoom = (21f / 9f) / PICTURE_ASPECT - 1f
    val move = offset * (room / usualRoom).coerceIn(0f, 1f)
    return (1f - pictureWidth) / 2f + move * pictureWidth
}

/** A [MiddleBackdrop] ready to draw: everything behind the picture is one small image */
internal class MiddleScene(
    val url: String,
    val picture: ImageBitmap,
    val background: ImageBitmap,
    val left: Float,
    val width: Float,
)

internal class MiddleSceneState {
    /** What is shown; the previous one until the next is ready, null for none */
    var shown by mutableStateOf<MiddleScene?>(null)

    /** The latest one could not be made */
    var failed by mutableStateOf(false)
}

/**
 * Composes what is behind the picture in [backdrop], in the colours of the theme
 */
@Composable
internal fun rememberMiddleScene(backdrop: MiddleBackdrop?): MiddleSceneState {
    val state = remember { MiddleSceneState() }
    val configuration = LocalConfiguration.current
    val screenAspect = configuration.screenWidthDp.toFloat() / configuration.screenHeightDp.coerceAtLeast(1)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val baseColor = MaterialTheme.colorScheme.background
    val themeGlow = LocalFluidTheme.current.glow
    LaunchedEffect(backdrop, screenAspect, layoutDirection, baseColor, themeGlow) {
        state.failed = false
        if (backdrop == null) {
            state.shown = null
            return@LaunchedEffect
        }
        val width = 960 // px, plenty for something this blurred
        val pictureWidth = PICTURE_ASPECT / screenAspect
        val left = middlePictureLeft(backdrop.mask.offset, pictureWidth)
        val scene =
            withContext(Dispatchers.Default) {
                try {
                    val size = Size(width.toFloat(), (width / screenAspect).roundToInt().toFloat())
                    val image = ImageBitmap(size.width.toInt(), size.height.toInt())
                    val scope = CanvasDrawScope()
                    scope.draw(density, layoutDirection, GraphicsCanvas(image), size) {
                        drawBehindMiddle(backdrop, left, pictureWidth, baseColor, themeGlow)
                    }
                    // The logo lies on both the background and the picture, so its contrast is
                    // measured on the two together
                    val screen = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
                    scope.draw(density, layoutDirection, GraphicsCanvas(screen.asImageBitmap()), size) {
                        drawMiddlePicture(backdrop.picture, left, pictureWidth)
                    }
                    CornerLogo.measureScreen(backdrop.url, screen)
                    MiddleScene(backdrop.url, backdrop.picture, image, left, pictureWidth)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not compose the background of the screensaver")
                    null
                }
            }
        state.failed = scene == null
        state.shown = scene
    }
    return state
}

private fun DrawScope.drawBehindMiddle(
    backdrop: MiddleBackdrop,
    left: Float,
    pictureWidth: Float,
    baseColor: Color,
    themeGlow: Float,
) {
    fun glow(color: Color) = glowColor(color.takeOrElse { Color.Transparent }, themeGlow)
    drawGlowBackground(
        baseColor = baseColor,
        glowPrimary = glow(backdrop.colors.primary),
        glowSecondary = glow(backdrop.colors.secondary),
        glowTertiary = glow(backdrop.colors.tertiary),
        isRtl = layoutDirection == LayoutDirection.Rtl,
    )
    val right = left + pictureWidth
    backdrop.mask.picture?.let { drawServerLayers(backdrop.layers, it, left, right) }

    // A side that is one flat colour goes on to the screen's edge in that colour. Behind the picture
    // it is whole this far in from the edge, and gone at the reach (shares of the screen's width)
    val solid = 0.05f
    val reach = 0.35f
    backdrop.mask.solidLeft?.let { color ->
        val full = (left + solid).coerceIn(0f, 0.998f)
        val gone = (left + reach).coerceIn(full + 0.001f, 1f)
        drawRect(Brush.horizontalGradient(0f to color, full to color, gone to color.copy(alpha = 0f)))
    }
    backdrop.mask.solidRight?.let { color ->
        val full = (right - solid).coerceIn(0.002f, 1f)
        val gone = (right - reach).coerceIn(0f, full - 0.001f)
        drawRect(Brush.horizontalGradient(gone to color.copy(alpha = 0f), full to color, 1f to color))
    }
}

private fun DrawScope.drawMiddlePicture(
    picture: ImageBitmap,
    left: Float,
    pictureWidth: Float,
) {
    drawImage(
        image = picture,
        dstOffset = IntOffset((size.width * left).roundToInt(), 0),
        dstSize = IntSize((size.width * pictureWidth).roundToInt(), size.height.roundToInt()),
    )
}

/**
 * Draws [scene] over the whole area, or nothing. A new one fades in over the one before it
 */
@Composable
internal fun MiddleBackdropScene(
    scene: MiddleScene?,
    crossfade: Duration,
    modifier: Modifier = Modifier,
) {
    val time = crossfade.inWholeMilliseconds.toInt()
    AnimatedContent(
        targetState = scene,
        label = "middle_backdrop",
        transitionSpec = {
            if (targetState == null) {
                EnterTransition.None togetherWith fadeOut(tween(time))
            } else {
                // The old one stays whole underneath, so nothing shows through halfway
                fadeIn(tween(time)) togetherWith fadeOut(tween(1, delayMillis = time))
            }
        },
        modifier = modifier,
    ) { shown ->
        Canvas(Modifier.fillMaxSize()) {
            if (shown != null) {
                drawImage(
                    image = shown.background,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                )
                drawMiddlePicture(shown.picture, shown.left, shown.width)
            }
        }
    }
}
