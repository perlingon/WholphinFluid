@file:OptIn(ExperimentalCoilApi::class)

package com.github.damontecres.wholphin.ui.nav

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImage
import coil3.compose.useExistingImageAsPlaceholder
import coil3.request.ImageRequest
import coil3.request.transitionFactory
import com.github.damontecres.wholphin.preferences.BackdropStyle
import com.github.damontecres.wholphin.services.BackdropMask
import com.github.damontecres.wholphin.services.BackdropResult
import com.github.damontecres.wholphin.services.ExtractedColors
import com.github.damontecres.wholphin.ui.CrossFadeFactory
import com.github.damontecres.wholphin.ui.components.BackdropGlows
import com.github.damontecres.wholphin.ui.components.BackdropImageAway
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.LocalFluidTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Shows the current backdrop images provided by [com.github.damontecres.wholphin.services.BackdropService]
 */
@Composable
fun Backdrop(
    drawerIsOpen: Boolean,
    backdropStyle: BackdropStyle,
    viewModel: ApplicationContentViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
    enableTopScrim: Boolean = true,
    useExistingImageAsPlaceholder: Boolean = false,
    crossfadeDuration: Duration = 800.milliseconds,
) {
    val backdrop by viewModel.backdropService.backdropFlow.collectAsStateWithLifecycle()
    Backdrop(
        backdrop = backdrop,
        drawerIsOpen = drawerIsOpen,
        backdropStyle = backdropStyle,
        modifier = modifier,
        enableTopScrim = enableTopScrim,
        useExistingImageAsPlaceholder = useExistingImageAsPlaceholder,
        crossfadeDuration = crossfadeDuration,
        prebakeColors = viewModel.backdropService::extractColorsFromBackdrop,
        findMask = viewModel.backdropService::findMask,
    )
}

/**
 * Shows the current backdrop images provided by the [BackdropResult]
 */
@Composable
fun Backdrop(
    backdrop: BackdropResult,
    drawerIsOpen: Boolean,
    backdropStyle: BackdropStyle,
    modifier: Modifier = Modifier,
    enableTopScrim: Boolean = true,
    useExistingImageAsPlaceholder: Boolean = false,
    crossfadeDuration: Duration = 800.milliseconds,
    prebakeColors: (suspend (String?) -> ExtractedColors?)? = null,
    // Looks up the server's finished version of an image ahead of time, see BackdropMaskService
    findMask: (suspend (String?, BackdropSize) -> BackdropMask?)? = null,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val baseBackgroundColor = MaterialTheme.colorScheme.background

    // How one backdrop gives way to the next, with timings as shares of crossfadeDuration (0.8 s
    // unless a page asks for something else).
    // When focus moves, the background darkens slightly; the sharp image stays as it is. When the
    // new backdrop is ready, the background crossfades to the new one while the darkening lifts,
    // and the sharp image crossfades to the new one a moment later
    val fadeOutShare = 0.4f // how long the background takes to darken
    val fadeInShare = 1f // how long each crossfade takes, and the darkening takes to lift
    val imageDelayShare = 0.05f // how long the sharp image waits after the background starts
    // How dark the background gets in between: 0 = not at all, 1 = fully black
    val dipDepth = 1f
    val dipColor = Color.Black
    val imageDelay = crossfadeDuration * imageDelayShare.toDouble()
    val fadeOut = crossfadeDuration * fadeOutShare.toDouble()
    val fadeIn = crossfadeDuration * fadeInShare.toDouble()
    // Used by the live (not baked) layers
    val imageFade = fadeIn
    val showGlows =
        backdrop.hasColors &&
            (backdropStyle == BackdropStyle.BACKDROP_DYNAMIC_COLOR || backdropStyle == BackdropStyle.UNRECOGNIZED)
    val animPrimary by animateColorAsState(
        backdrop.primaryColor.takeOrElse { Color.Transparent },
        animationSpec = tween(1250),
        label = "dynamic_backdrop_primary",
    )
    val animSecondary by animateColorAsState(
        backdrop.secondaryColor.takeOrElse { Color.Transparent },
        animationSpec = tween(1250),
        label = "dynamic_backdrop_secondary",
    )
    val animTertiary by animateColorAsState(
        backdrop.tertiaryColor.takeOrElse { Color.Transparent },
        animationSpec = tween(1250),
        label = "dynamic_backdrop_tertiary",
    )
    val themeGlow = LocalFluidTheme.current.glow

    fun Color.intensified() = glowColor(this, themeGlow)
    val glowPrimary = animPrimary.intensified()
    val glowSecondary = animSecondary.intensified()
    val glowTertiary = animTertiary.intensified()
    // Shared with the row panel on details pages, which draws a darker copy of the glows
    SideEffect {
        BackdropGlows.primary = if (showGlows) glowPrimary else Color.Transparent
        BackdropGlows.secondary = if (showGlows) glowSecondary else Color.Transparent
        BackdropGlows.tertiary = if (showGlows) glowTertiary else Color.Transparent
    }

    // The same drawing serves the live layers and the baked background image
    fun glowPainter(
        glowPrimary: Color,
        glowSecondary: Color,
        glowTertiary: Color,
    ): DrawScope.() -> Unit = { drawGlowBackground(baseBackgroundColor, glowPrimary, glowSecondary, glowTertiary, isRtl) }
    // Live version, following the animated colours
    val drawGlows = glowPainter(glowPrimary, glowSecondary, glowTertiary)
    // Plain background for when there are no glows to show
    val drawPlain: DrawScope.() -> Unit = { drawRect(color = baseBackgroundColor) }

    // true = the background (glows + blurred layers) is composed once per backdrop into a small
    // image and shown as a single layer, which is much cheaper to draw.
    // false = every layer is drawn live, so the values below respond to Live Edit while tuning
    val bakeBackground = true

    if (showGlows && !bakeBackground) {
        Box(modifier = modifier.fillMaxSize().drawBehind(drawGlows))
    }
    if (backdropStyle != BackdropStyle.BACKDROP_NONE) {
        BoxWithConstraints(
            modifier = modifier.fillMaxSize(),
        ) {
            // Tuning values, kept local so Live Edit picks up changes.
            // Sizes work like CSS viewport units: vw = share of screen width, vh = share of
            // screen height (1f = 100)
            val vw = maxWidth
            val vh = maxHeight
            // shape of the backdrop images themselves (Jellyfin backdrops are 16:9)
            val imageAspect = 16f / 9f

            // width: clamp(min, target, max), set in FluidLayout so the headline block can
            // line up with it
            // tallest the image may get; anything beyond this is cropped
            val heightMax = vh * 1.8f

            // Where the image lies on this page: from the layouts in the backdrop recipe (see
            // FluidLayout.backdropPlace)
            val imagePlace = FluidLayout.backdropPlace()
            val imageWidth = imagePlace.width
            // When the width changes (the movie page has a wider image than the carousels), the
            // sharp image grows or shrinks to it smoothly. Drawn scaled, so nothing is laid out or
            // loaded again on the way. Tuning value, kept local so Live Edit picks it up
            val imageResizeDuration = 250 // ms
            val shownImageWidth =
                animateDpAsState(
                    imageWidth,
                    animationSpec = tween(imageResizeDuration, easing = FastOutSlowInEasing),
                    label = "backdrop_image_width",
                )
            // The image stops short of the screen's right edge by the right margin, and starts
            // this far down from the top (see FluidLayout.backdropPlace)
            val imageEdgeMargin = imagePlace.right
            val imageTopMargin = imagePlace.top
            // The page's own fade over the image, from its layout. Off in today's recipe
            val pageMask = FluidLayout.backdropPageMask()
            val imageHeight = (imageWidth / imageAspect).coerceAtMost(heightMax)
            // The tiles: copies of the backdrop image, usually blurred, that make up the baked
            // background on top of the colour glows. They are drawn in order, each one blending
            // with everything before it. They only exist when the background is baked.
            //
            // They are placed on a 16:9 screen which is laid out so that its picture is where the
            // image is (see recipeScreen), so they follow the image on every page and screen.
            // "The screen" below is that one
            //
            // Every tile has the same settings, and any it does not mention keep their default:
            // - left: where the tile's left edge sits across the screen, as a share of its width
            //     0f = at the screen's left edge, 0.5f = halfway across,
            //     -0.2f = starts a fifth of a screen off to the left
            // - top: where the tile's top edge sits down the screen, as a share of its height
            //     0f = at the top of the screen, 0.5f = halfway down,
            //     -0.1f = starts a little above the screen
            // - width: as a share of the screen's width (1f = as wide as the screen)
            // - height: as a share of the screen's height (1f = as tall as the screen). The
            //   picture is squeezed or pulled to fit, so width and height together set its shape
            // - flip, flipVertical: mirrored left to right, or upside down, in place
            // - rotation: turned about its own middle, in degrees (positive = clockwise)
            // - skewX, skewY: slanted about its own middle, in degrees. skewX leans the sides
            //   (positive = the bottom moves right), skewY the top and bottom (positive = the
            //   right side moves down)
            // - stretch: the picture pulled out towards one edge, the nearest part the most, e.g.
            //   stretch = Stretch(StretchEdge.RIGHT, 1.5f). Strength 0f = none, 1f = clear,
            //   2f = strong, 4f = very strong. The edge is as the tile appears on screen
            // - resolution: width in pixels of the image stretched over the tile (lower = blurrier)
            // - smooth: extra blur on this tile alone, as a share of the screen's width
            // - feather: soft edges, see mirrorFeather below
            // - layers: how it is drawn, bottom to top, as blend mode to opacity. This is also
            //   where a tile's strength is set: BlendMode.SrcOver to 0.5f is a plain half-strength tile
            //
            // The mirror tiles: blurred together as one group (groupSmooth) and blended as one
            // (groupLayers, groupOpacity, further down) over the glows and the main tile
            val mirrorTiles =
                buildList {
                    addAll(
                        listOf(
                            // right reflection
                            Tile(
                                reflects = ImageEdge.RIGHT,
                                left = 0.66f,
                                top = -0.3f,
                                skewY = -20f,
                                width = 0.45f,
                                height = 0.69f,
                                stretch = Stretch(StretchEdge.LEFT, 5f),
                                flip = true,
                                flipVertical = false,
                                resolution = 340,
                                smooth = 0.0005f,
                                feather = Feather(0f, 0.01f, 0.1f, 0.1f),
                                layers = listOf(BlendMode.Overlay to 1f),
                            ),
                            Tile(
                                reflects = ImageEdge.RIGHT,
                                left = 0.703f,
                                top = 0.26f,
                                width = 0.4f,
                                height = 0.5f,
                                stretch = Stretch(StretchEdge.LEFT, 4f),
                                flip = true,
                                flipVertical = false,
                                resolution = 240,
                                smooth = 0.02f,
                                feather = Feather(0.14f, 0.01f, 0.5f, 0.1f),
                                layers = listOf(BlendMode.SrcOver to 0.9f),
                            ),
                            // left reflection
                            Tile(
                                reflects = ImageEdge.LEFT,
                                left = -0.72f,
                                top = 0.5f,
                                width = 1.3f,
                                height = 0.45f,
                                flip = true,
                                stretch = Stretch(StretchEdge.TOP, 8.9f),
                                flipVertical = true,
                                resolution = 50,
                                smooth = 0f,
                                feather = Feather(0f, 0.1f, 0.32f, 1f),
                                layers = listOf(BlendMode.SrcOver to 1f),
                            ),
                            Tile(
                                reflects = ImageEdge.LEFT,
                                left = -0.1f,
                                top = -0.035f,
                                skewY = 3.41f,
                                stretch = Stretch(StretchEdge.RIGHT, 6.3f),
                                feather = Feather(0f, 0.02f, 0.07f, 0f),
                                width = 0.7f,
                                height = 0.7f,
                                flip = true,
                                resolution = 330,
                                smooth = 0.008f,
                                layers = listOf(BlendMode.SrcOver to 1f),
                            ),
                            // lower left reflection mirror
                            Tile(
                                reflects = ImageEdge.LEFT,
                                left = 0.2f,
                                top = 0.61f,
                                width = 0.95f,
                                height = 0.7f,
                                flip = true,
                                flipVertical = true,
                                resolution = 80,
                                smooth = 0.00001f,
                                layers = listOf(BlendMode.SrcOver to 0.5f),
                            ),
                            Tile(
                                reflects = ImageEdge.LEFT,
                                left = 0f,
                                top = 0.3f,
                                width = 0.4f,
                                height = 1.85f,
                                skewX = 35.85f,
                                flip = true,
                                stretch = Stretch(StretchEdge.BOTTOM, 0.9f),
                                flipVertical = true,
                                resolution = 50,
                                smooth = 0.01f,
                                feather = Feather(0.32f, 0.2f, 0.12f, 0.2f),
                                layers = listOf(BlendMode.Overlay to 1f),
                            ),
                            Tile(
                                reflects = ImageEdge.LEFT,
                                left = -0.17f,
                                top = -0.6f,
                                width = 0.4f,
                                height = 1.85f,
                                skewX = -11.85f,
                                flip = true,
                                stretch = Stretch(StretchEdge.BOTTOM, 0.9f),
                                flipVertical = false,
                                resolution = 50,
                                smooth = 0.01f,
                                feather = Feather(0.32f, 0.2f, 0.12f, 0.2f),
                                layers = listOf(BlendMode.Overlay to 0.8f),
                            ),
                            // bottom reflection
                            Tile(
                                reflects = ImageEdge.BOTTOM,
                                left = 0.42f,
                                top = 0.409f,
                                width = 0.54f,
                                height = 0.72f,
                                flip = false,
                                flipVertical = true,
                                stretch = Stretch(StretchEdge.TOP, 1.7f),
                                resolution = 120,
                                smooth = 0.001f,
                                feather = Feather(0.2f, 0.5f, 0f, 0.5f),
                                layers = listOf(BlendMode.SrcOver to 1f),
                            ),
                            Tile(
                                reflects = ImageEdge.BOTTOM,
                                left = 0.22f,
                                top = 0.45f,
                                width = 0.58f,
                                height = 0.42f,
                                flip = false,
                                flipVertical = true,
                                stretch = Stretch(StretchEdge.LEFT, 2f),
                                resolution = 120,
                                rotation = 5f,
                                smooth = 0.01f,
                                feather = Feather(0.1f, 0.3f, 0.8f, 0.5f),
                                layers = listOf(BlendMode.Screen to 1f),
                            ),
                            Tile(
                                reflects = ImageEdge.BOTTOM,
                                left = 0.435f,
                                top = 0.675f,
                                width = 0.52f,
                                height = 0.28f,
                                flip = false,
                                rotation = 3f,
                                flipVertical = true,
                                stretch = Stretch(StretchEdge.TOP, 2.2f),
                                resolution = 120,
                                smooth = 0.01f,
                                feather = Feather(0.05f, 0.3f, 0.6f, 0.3f),
                                layers = listOf(BlendMode.SrcOver to 1f),
                            ),
                        ),
                    )
                }
            // Soft edges on the mirror tiles: how far in from each side they fade out, as a share
            // of the tile's own width and height. 0f = hard edges, 0.2f = the outer fifth fades,
            // 0.5f = fades all the way to the middle. Written like CSS: Feather(all),
            // Feather(top and bottom, left and right) or Feather(top, right, bottom, left), as
            // the tile appears on screen. A tile can set its own with feather = Feather(…)
            val mirrorFeather = Feather(0.2f)

            fun List<Tile>.withFeather() = map { if (it.feather == null) it.copy(feather = mirrorFeather) else it }

            // The main tile: on its own, with its own blend modes, drawn over the mirror tiles
            // after they have been blurred and blended as a group
            val mainTile =
                Tile(
                    left = -0.2f,
                    top = -0.22f,
                    width = 1.2f,
                    height = 1.3f,
                    skewY = 12f,
                    stretch = Stretch(StretchEdge.LEFT, 1f),
                    feather = Feather(0f, 0.6f, 0.3f, 0.23f),
                    flip = false,
                    flipVertical = false,
                    resolution = 200,
                    smooth = 0.01f,
                    layers =
                        listOf(
                            BlendMode.Multiply to 0.1f,
                            BlendMode.Softlight to 0.2f,
                            BlendMode.Screen to 0.1f,
                        ),
                    // When an edge of the image is flat, it is drawn at this share of the above,
                    // so it does not wash out the flat edge colour
                    flatEdgeOpacity = 0f,
                )
            // Switch for the main tile: true = on, false = off
            val showMainTile = true
            // Development aid: when above 0, every tile and the baked image itself use this
            // resolution (pixels wide) instead of their own, to see the layout sharply, e.g. 700.
            // 0 = off. Kept here so Live Edit picks it up
            val debugResolution = 0
            // The recipe the server bakes with (assets/backdrop/background.json, see
            // BackdropRecipe). When it can be read, its tiles and values are used here, so a
            // background baked on the device matches the server's; the values in this file are
            // only the fallback
            // A layout with mirror tiles of its own (backgrounds in the recipe) bakes with those
            val fullRecipe = rememberBackdropRecipe()
            val shownLayout = fullRecipe?.layouts?.nameOf(BackdropSize.current())
            val recipe = fullRecipe?.forLayout(shownLayout)
            val recipePicture = recipe?.picture ?: RecipePicture()
            val tiles =
                (
                    recipe?.tiles
                        ?: if (showMainTile) {
                            mirrorTiles.withFeather() + mainTile.copy(onTop = true)
                        } else {
                            mirrorTiles.withFeather()
                        }
                ).let { all ->
                    if (debugResolution > 0) all.map { it.copy(resolution = debugResolution) } else all
                }
            // Flat edges: a tile marked with reflects = ImageEdge.LEFT, BOTTOM or RIGHT is left
            // out when that edge of the image is one flat colour (plain backgrounds in animation,
            // black bars), since reflecting it would only add a flat patch.
            // How much of the edge is checked, in pixels of a 1920 wide image
            val flatEdgeStrip = recipe?.let { it.flatEdgeStrip * 1920f } ?: 3f
            // How much the colours along the edge may vary and still count as flat, in steps of
            // 0 to 255: higher = more edges count as flat
            val flatEdgeTolerance = recipe?.flatEdgeTolerance ?: 8f
            // Dark edges must be more uniform to count as flat: their faint detail still makes
            // good blurry reflections, so only near solid black (bars) is left out. When an
            // edge's average brightness is at or below flatEdgeDarkLevel (0 to 255), it uses
            // flatEdgeDarkTolerance instead: lower = stricter
            val flatEdgeDarkLevel = recipe?.flatEdgeDarkLevel ?: 40f
            val flatEdgeDarkTolerance = recipe?.flatEdgeDarkTolerance ?: 3f
            // When the image's left or right edge is flat, the colour base takes that edge's colour
            // on the same side of the screen, so the image melts into it. The colour is full from
            // the screen's edge to just past the image's edge, so the image's edge always sits on
            // it, then fades out further in, behind the image.
            // flatEdgeTint: how strongly, 0 = not at all, 1 = fully that colour.
            // flatEdgeTintSolid: how far past the image's edge it stays full, as a share of the screen's width.
            // flatEdgeTintReach: how far past the image's edge it has faded out, as a share of the screen's width
            val flatEdgeTint = recipe?.edgeTint ?: 1f
            val flatEdgeTintSolid = recipe?.edgeTintSolid ?: 0.05f
            val flatEdgeTintReach = recipe?.edgeTintReach ?: 0.35f

            // Where the image's edges sit across the screen, as shares of its width, and its top
            // down the screen, as a share of its height
            fun imageLeftShare(place: BackdropPlace) = if (isRtl) place.right / vw else 1f - (place.right + place.width) / vw

            fun imageRightShare(place: BackdropPlace) = imageLeftShare(place) + place.width / vw

            fun imageTopShare(place: BackdropPlace) = place.top / vh
            // Vignettes over the background and the sharp image: clear at the centre, darkening
            // outwards. Each one has:
            // - centerX, centerY: the centre as a share of the screen (0f, 0f is the top-left
            //   corner, 1f, 0f the top-right)
            // - radius: as a share of the screen's diagonal (1 reaches the opposite corner).
            //   With a widthToHeight other than 1 this is the vertical radius
            // - widthToHeight: the shape. 1 = a circle, 2 = twice as wide as tall, 0.5 = twice as
            //   tall as wide
            // - stops: "position to darkness", where position is the share of the way from the
            //   centre to the radius and darkness is how black it gets there (0f = untouched,
            //   1f = black)
            // They are drawn in order, each on top of the one before
            // Switch for all the vignettes at once: true = on, false = off
            val showVignettes = true
            // Side shade, so the clock and tabs stay readable: darkest at its centre on the top
            // edge, fading out downwards. A wide, flat ellipse, so it spans the whole top.
            val sideShade =
                Vignette(
                    centerX = 0.7f,
                    centerY = 0.2f,
                    radius = 0.68f,
                    widthToHeight = 1f,
                    stops =
                        listOf(
                            0f to 0f,
                            0.27f to 0f,
                            0.65f to 0.5f,
                            1f to 0.7f,
                        ),
                    blendMode = BlendMode.Overlay,
                )
            val vignettes =
                if (showVignettes) {
                    if (enableTopScrim) listOf(sideShade) else emptyList()
                } else {
                    emptyList()
                }

            // Draws the vignette for a screen of the given size. origin is where the area being
            // drawn into sits on that screen, so a smaller layer (the sharp image) gets the part
            // of the vignette that falls on it
            fun DrawScope.vignette(
                screen: Size,
                origin: Offset,
                mode: BlendMode,
                // Used instead of every vignette's own blend mode, see the sharp image below
                force: BlendMode? = null,
            ) {
                val diagonal = sqrt(screen.width * screen.width + screen.height * screen.height)
                vignettes.forEach { vignette ->
                    val centerX = if (isRtl) 1f - vignette.centerX else vignette.centerX
                    val center =
                        Offset(
                            screen.width * centerX - origin.x,
                            screen.height * vignette.centerY - origin.y,
                        )
                    val stretch = vignette.widthToHeight.coerceAtLeast(0.01f)
                    // Stretch a circle sideways into an ellipse. The rectangle is sized so that,
                    // once stretched, it still covers the whole area
                    scale(scaleX = stretch, scaleY = 1f, pivot = center) {
                        val left = center.x - center.x / stretch
                        val right = center.x + (size.width - center.x) / stretch
                        drawRect(
                            brush =
                                Brush.radialGradient(
                                    colorStops =
                                        vignette.stops
                                            .map { (position, darkness) ->
                                                position to Color.Black.copy(alpha = darkness)
                                            }.toTypedArray(),
                                    center = center,
                                    radius = diagonal * vignette.radius,
                                ),
                            topLeft = Offset(left, 0f),
                            size = Size(right - left, size.height),
                            blendMode = force ?: if (vignette.blendMode == BlendMode.SrcOver) mode else vignette.blendMode,
                        )
                    }
                }
            }
            val drawVignette: DrawScope.() -> Unit = { vignette(size, Offset.Zero, BlendMode.SrcOver) }
            val screenWidthPx = constraints.maxWidth.toFloat()
            val screenHeightPx = constraints.maxHeight.toFloat()
            // What is on screen right now. It trails behind the backdrop that has been asked for:
            // the change only happens once the new background is ready and the dimming is done
            val shownImageUrl = remember { mutableStateOf(backdrop.imageUrl) }
            val shownBackground = remember { mutableStateOf<ImageBitmap?>(null) }
            // The sharp image's width each background was made for, so a background can be scaled
            // along with the image while the width changes (see shownImageWidth)
            val bakedImageWidths = remember { WeakHashMap<ImageBitmap, Dp>() }
            // The sharp image that has finished loading, to know when it is safe to lift the black
            val loadedImageUrl = remember { mutableStateOf<String?>(null) }
            // Raised when the sharp image failed to load, to ask for it again
            val imageRetry = remember { mutableIntStateOf(0) }
            val retryScope = androidx.compose.runtime.rememberCoroutineScope()
            // How much black is over the backdrop at the moment, 0 to 1
            val dip = remember { Animatable(0f) }
            // How visible the sharp image is, 0 to 1. Right after opening a page that asked for it
            // (see BackdropInstant), the old backdrop is gone at once: the image is hidden and the
            // background covered in black, and the new ones fade in over the black when ready
            val imageShown = remember { Animatable(1f) }
            // The last page opening (BackdropInstant.requests) that has blacked out the backdrop
            val handledInstant = remember { IntArray(1) }
            if (bakeBackground) {
                val context = LocalContext.current
                val density = LocalDensity.current
                val layoutDirection = LocalLayoutDirection.current
                // Size of the baked image; it is soft everywhere, so it can be small
                val bakeWidth = if (debugResolution > 0) debugResolution else recipe?.width ?: 390
                // Extra smoothing of the baked glows and blur, as a share of the screen width:
                // 0 = none, 0.01 = a soft blur about 1% of the screen wide. Only applies when baked
                val bakeSmooth = recipe?.smooth ?: 0.0039f // the final blur, over everything: glows and all tiles
                // Development aid: true bakes without any smoothing (bakeSmooth, groupSmooth and each
                // tile's smooth), to see the tiles as they are. Kept here so Live Edit picks it up
                val debugNoSmoothing = false
                // Blur of the mirror tiles as one group, before they are blended over the main
                // tile. Same scale as bakeSmooth
                val groupSmooth = 0f
                // How the blurred mirror tiles are blended onto the glows, bottom to top, as blend
                // mode to opacity, and the opacity of the group as a whole
                val groupLayers =
                    recipe?.groupLayers
                        ?: listOf(BlendMode.Overlay to 1f, BlendMode.Softlight to 0.9f, BlendMode.SrcOver to 0.9f)
                val groupOpacity = 1f
                // Rounded fade around the group: an ellipse on the tiles' 16:9 screen, solid in the middle and
                // fading out towards its rim on every side; outside it the group is left out.
                // Applied to the blurred group before it is blended. Stops are "position to
                // opacity", from the centre (0f) out to the rim (1f)
                val showGroupFade = true
                val recipeFade = recipe?.groupFade
                val groupFade =
                    recipeFade?.stops ?: listOf(
                        0f to 1f,
                        0.28f to 0.9f,
                        0.32f to 0.67f,
                        0.6f to 0.2f,
                        1f to 0.1f,
                    )
                // Centre of the ellipse, as shares of that screen's width and height
                val groupFadeCenterX = recipeFade?.centerX ?: 1f
                val groupFadeCenterY = recipeFade?.centerY ?: 0.3f
                // Size of the ellipse from its centre to its rim, as shares of the screen's width
                // and height. 0.5f, 0.5f with the centre in the middle just touches the screen's edges
                val groupFadeWidth = recipeFade?.width ?: 1f
                val groupFadeHeight = recipeFade?.height ?: 1.2f
                val groupMask: DrawScope.(Rect) -> Unit = { screen ->
                    if (showGroupFade) {
                        val center =
                            Offset(
                                screen.left + screen.width * groupFadeCenterX,
                                screen.top + screen.height * groupFadeCenterY,
                            )
                        val radiusX = (screen.width * groupFadeWidth).coerceAtLeast(1f)
                        val radiusY = (screen.height * groupFadeHeight).coerceAtLeast(1f)
                        // A circle squashed to the ellipse's height. The rectangle covers the whole
                        // screen, so everything outside the ellipse is cleared too
                        val stretch = radiusY / radiusX
                        scale(scaleX = 1f, scaleY = stretch, pivot = center) {
                            val top = center.y - center.y / stretch
                            val bottom = center.y + (size.height - center.y) / stretch
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colorStops =
                                            groupFade
                                                .map { (position, opacity) -> position to Color.Black.copy(alpha = opacity) }
                                                .toTypedArray(),
                                        center = center,
                                        radius = radiusX,
                                    ),
                                topLeft = Offset(0f, top),
                                size = Size(size.width, bottom - top),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                }
                val bakeHeight = (bakeWidth * (maxHeight / maxWidth)).toInt().coerceAtLeast(1)

                // The baked version uses the colours the glows are heading for, not the animated
                // ones, so it is composed once per backdrop instead of on every animation frame
                fun targetGlow(color: Color) = color.takeOrElse { Color.Transparent }.intensified()

                // Everything a baked image depends on; also its key in the cache
                fun bakeKeyFor(
                    imageUrl: String?,
                    primary: Color,
                    secondary: Color,
                    tertiary: Color,
                    glows: Boolean,
                    mask: BackdropMask?,
                    place: BackdropPlace = imagePlace,
                ): List<Any?> =
                    listOf(
                        imageUrl,
                        // Saved backgrounds are kept apart per recipe version and per layout
                        listOf(recipe?.version, shownLayout),
                        // The tiles are made from the image as the finished version shows it
                        mask?.let { listOf(it.version, it.mirror, it.shift, it.layers.map { layer -> layer.name }) },
                        listOf(primary, secondary, tertiary, baseBackgroundColor),
                        listOf(glows, isRtl, bakeWidth, bakeHeight),
                        tiles,
                        recipePicture,
                        listOf(
                            flatEdgeStrip,
                            flatEdgeTolerance,
                            flatEdgeDarkLevel,
                            flatEdgeDarkTolerance,
                            flatEdgeTint,
                            flatEdgeTintSolid,
                            flatEdgeTintReach,
                            imageLeftShare(place),
                            imageRightShare(place),
                            imageTopShare(place),
                        ),
                        vignettes,
                        bakeSmooth,
                        groupSmooth,
                        groupLayers,
                        groupOpacity,
                        listOf(showGroupFade, groupFade, groupFadeCenterX, groupFadeCenterY, groupFadeWidth, groupFadeHeight),
                        BackdropDebug.outlineCopies,
                        debugNoSmoothing,
                    )

                suspend fun bakeFor(
                    imageUrl: String?,
                    primary: Color,
                    secondary: Color,
                    tertiary: Color,
                    glows: Boolean,
                    mask: BackdropMask?,
                    place: BackdropPlace = imagePlace,
                ): ImageBitmap? =
                    bakeBackdropBackground(
                        context = context,
                        imageUrl = imageUrl,
                        width = bakeWidth,
                        height = bakeHeight,
                        density = density,
                        layoutDirection = layoutDirection,
                        imageAspect = imageAspect,
                        tiles = tiles,
                        picture = recipePicture,
                        flatEdgeStrip = flatEdgeStrip / 1920f,
                        flatEdgeTolerance = flatEdgeTolerance,
                        flatEdgeDarkLevel = flatEdgeDarkLevel,
                        flatEdgeDarkTolerance = flatEdgeDarkTolerance,
                        flatEdgeTint = flatEdgeTint,
                        flatEdgeTintSolid = flatEdgeTintSolid,
                        flatEdgeTintReach = flatEdgeTintReach,
                        imageLeft = imageLeftShare(place),
                        imageRight = imageRightShare(place),
                        imageTop = imageTopShare(place),
                        drawBackground = if (glows) glowPainter(primary, secondary, tertiary) else drawPlain,
                        drawOverlay = drawVignette,
                        groupSmoothRadius = (bakeWidth * groupSmooth).roundToInt(),
                        groupLayers = groupLayers,
                        groupOpacity = groupOpacity,
                        groupMask = groupMask,
                        smoothRadius = (bakeWidth * bakeSmooth).roundToInt(),
                        outlineCopies = BackdropDebug.outlineCopies,
                        noSmoothing = debugNoSmoothing,
                        mask = mask,
                    )

                val targetPrimary = targetGlow(backdrop.primaryColor)
                val targetSecondary = targetGlow(backdrop.secondaryColor)
                val targetTertiary = targetGlow(backdrop.tertiaryColor)
                val bakeKey =
                    bakeKeyFor(
                        backdrop.imageUrl,
                        targetPrimary,
                        targetSecondary,
                        targetTertiary,
                        showGlows,
                        backdrop.mask,
                    )
                // The finished background, together with the image it was made for
                val baked by produceState<Pair<String?, ImageBitmap>?>(null, bakeKey, backdrop.colorsPending) {
                    if (backdrop.imageUrl == null) {
                        // No image: either the page was left (clear the background) or a new
                        // backdrop is on its way (keep showing the current one until it arrives)
                        if (!backdrop.hasColors) value = null
                        return@produceState
                    }
                    // The colours for this image are not in yet; wait for them
                    if (backdrop.colorsPending) return@produceState
                    // The sharp image shows the server's finished version once this background is shown
                    backdrop.mask?.let { masksByImage.put(backdrop.imageUrl, it) }
                    // Already made for this backdrop
                    bakedBackgrounds.load(bakeKey)?.let {
                        bakedImageWidths[it] = imageWidth
                        value = backdrop.imageUrl to it
                        return@produceState
                    }
                    // The image may be slow to arrive (a sleeping disk), so a failed bake is tried
                    // again a few times
                    var result: ImageBitmap? = null
                    var attempt = 0
                    while (result == null && attempt < 4) {
                        if (attempt > 0) delay(3_000L * attempt)
                        result =
                            bakeFor(
                                backdrop.imageUrl,
                                targetPrimary,
                                targetSecondary,
                                targetTertiary,
                                showGlows,
                                backdrop.mask,
                            )
                        attempt++
                    }
                    // Keep showing the previous background if this one could not be made
                    if (result != null) {
                        bakedBackgrounds.put(bakeKey, result)
                        bakedImageWidths[result] = imageWidth
                        value = backdrop.imageUrl to result
                    }
                }

                // Text on a light backdrop turns almost black (see BackdropContrast). Each area is
                // checked on the background being shown, and for the clock also on the top right
                // corner of the sharp image. Tuning values, kept local so Live Edit picks them up.
                // Areas are shares of the screen: left, top, right, bottom
                val headerArea = listOf(0f, 0.08f, 0.5f, 0.55f)
                val rowsArea = listOf(0f, 0.55f, 0.5f, 0.95f)
                val clockArea = listOf(0.82f, 0f, 1f, 0.12f)
                // Share of an area's pixels that may be lighter than the level it is judged by:
                // 0.8f = judged by its lightest fifth, so a bright patch behind the text counts
                val contrastPercentile = 0.8f
                // Relative luminance (0 = black, 1 = white) above which text turns dark, and below
                // which it turns white again. The gap keeps it from flipping back and forth
                val darkTextAbove = 0.32f
                val whiteTextBelow = 0.26f
                val contrastBackground = shownBackground.value
                val contrastImageUrl = shownImageUrl.value
                LaunchedEffect(contrastBackground, contrastImageUrl) {
                    if (contrastBackground == null) {
                        BackdropContrast.reset()
                        return@LaunchedEffect
                    }
                    withContext(Dispatchers.Default) {
                        // Already measured by the prebaker when this backdrop was prepared
                        val levels =
                            BackdropContrast.measuredLevels(contrastImageUrl)
                                ?: measureBackdropContrast(
                                    context,
                                    contrastBackground.asAndroidBitmap(),
                                    contrastImageUrl,
                                    headerArea,
                                    rowsArea,
                                    clockArea,
                                    contrastPercentile,
                                ).also { found -> contrastImageUrl?.let { BackdropContrast.storeLevels(it, found) } }

                        fun isLight(
                            luminance: Float,
                            wasLight: Boolean,
                        ) = if (wasLight) luminance > whiteTextBelow else luminance > darkTextAbove
                        withContext(Dispatchers.Main) {
                            BackdropContrast.headerLevel = levels.header
                            BackdropContrast.headerIsLight = isLight(levels.header, BackdropContrast.headerIsLight)
                            BackdropContrast.rowsIsLight = isLight(levels.rows, BackdropContrast.rowsIsLight)
                            BackdropContrast.clockIsLight = isLight(levels.clock, BackdropContrast.clockIsLight)
                        }
                    }
                }
                // Kept in its own file: an onDispose here breaks Live Edit for all of Backdrop.kt
                ResetBackdropContrastOnLeave()

                // Runs the change from one backdrop to the next. It restarts whenever the
                // backdrop or its background changes, and picks up from however dark it is
                LaunchedEffect(backdrop.itemId, backdrop.imageUrl, backdrop.colorsPending, baked, BackdropInstant.requests) {
                    val imageUrl = backdrop.imageUrl
                    if (BackdropInstant.active()) {
                        val lifting = tween<Float>(fadeIn.inWholeMilliseconds.toInt())
                        val ready = baked
                        val isReady = imageUrl != null && !backdrop.colorsPending && ready != null && ready.first == imageUrl
                        if (handledInstant[0] != BackdropInstant.requests) {
                            // A page was just opened: the old backdrop goes at once
                            handledInstant[0] = BackdropInstant.requests
                            dip.snapTo(1f)
                            imageShown.snapTo(0f)
                            // If the new page keeps the same backdrop nothing changes, so after a
                            // while it comes back by itself (a change before that restarts this)
                            if (!isReady) return@LaunchedEffect
                            delay(1_500)
                        } else if (!isReady) {
                            // Still on its way: stay black
                            dip.snapTo(1f)
                            imageShown.snapTo(0f)
                            return@LaunchedEffect
                        }
                        // Ready: in place under the black, then both fade in once the image has loaded
                        shownBackground.value = ready!!.second
                        shownImageUrl.value = imageUrl
                        withTimeoutOrNull(1_500) { snapshotFlow { loadedImageUrl.value }.first { it == imageUrl } }
                        coroutineScope {
                            launch { imageShown.animateTo(1f, lifting) }
                            dip.animateTo(0f, lifting)
                        }
                        return@LaunchedEffect
                    }
                    // Outside a page opening the image is always visible
                    if (imageShown.value < 1f) launch { imageShown.animateTo(1f, tween<Float>(fadeIn.inWholeMilliseconds.toInt())) }
                    val depth = dipDepth.coerceIn(0f, 1f)
                    val dimming = tween<Float>(fadeOut.inWholeMilliseconds.toInt())
                    val lifting = tween<Float>(fadeIn.inWholeMilliseconds.toInt())
                    val ready = baked
                    if (backdrop.colorsPending) {
                        // Focus has moved and the new backdrop is not complete yet: darken the
                        // background and wait
                        dip.animateTo(depth, dimming)
                    } else if (imageUrl == null) {
                        // Nothing to show (the page was left, or the item has no backdrop)
                        dip.animateTo(depth, dimming)
                        shownImageUrl.value = null
                        if (!backdrop.hasColors) shownBackground.value = null
                        dip.animateTo(0f, lifting)
                    } else if (ready != null && ready.first == imageUrl) {
                        if (shownBackground.value !== ready.second) {
                            // The same image made again for a new width only crossfades; it has
                            // been scaled to that width already (see shownImageWidth)
                            if (shownImageUrl.value != imageUrl) dip.animateTo(depth, dimming)
                            shownBackground.value = ready.second
                        }
                        coroutineScope {
                            // The sharp image follows a moment after the background
                            launch {
                                if (shownImageUrl.value != imageUrl) {
                                    delay(imageDelay)
                                    shownImageUrl.value = imageUrl
                                }
                            }
                            dip.animateTo(0f, lifting)
                        }
                    }
                    // Otherwise the background for this image is still being made; this runs
                    // again when it arrives
                }

                // Preparing backgrounds ahead of time, for the items whose cards are on screen.
                // The colours are found the same way as when an item gets focus, so what is
                // prepared here is exactly what the lookup above will ask for later
                if (prebakeColors != null) {
                    val dynamicColors =
                        backdropStyle == BackdropStyle.BACKDROP_DYNAMIC_COLOR ||
                            backdropStyle == BackdropStyle.UNRECOGNIZED
                    // Not always the size on screen now: the row below may show a larger image
                    val usualPlace = FluidLayout.backdropPlace(BackdropSize.USUAL)
                    val smallPlace = FluidLayout.backdropPlace(BackdropSize.SMALL)
                    val widePlace = FluidLayout.backdropPlace(BackdropSize.WIDE)
                    val seriesPlace = FluidLayout.backdropPlace(BackdropSize.SERIES)
                    val prebake: suspend (String, BackdropSize) -> Unit = prebake@{ imageUrl, imageSize ->
                        // The tiles and values here are the shown layout's. A page whose layout
                        // has mirror tiles of its own is baked when it is shown instead
                        if (fullRecipe?.forLayout(fullRecipe.layouts.nameOf(imageSize)) != recipe) return@prebake
                        val place =
                            when (imageSize) {
                                BackdropSize.USUAL -> usualPlace
                                BackdropSize.SMALL -> smallPlace
                                BackdropSize.WIDE -> widePlace
                                BackdropSize.SERIES -> seriesPlace
                            }
                        val colors = if (dynamicColors) prebakeColors(imageUrl) else ExtractedColors.DEFAULT
                        if (colors != null) {
                            val glows =
                                dynamicColors &&
                                    (colors.primary.isSpecified || colors.secondary.isSpecified || colors.tertiary.isSpecified)
                            val primary = targetGlow(colors.primary)
                            val secondary = targetGlow(colors.secondary)
                            val tertiary = targetGlow(colors.tertiary)
                            val mask = findMask?.invoke(imageUrl, imageSize)
                            mask?.let { masksByImage.put(imageUrl, it) }
                            val key = bakeKeyFor(imageUrl, primary, secondary, tertiary, glows, mask, place)
                            val baked =
                                bakedBackgrounds.load(key)
                                    ?: bakeFor(imageUrl, primary, secondary, tertiary, glows, mask, place)?.also {
                                        bakedBackgrounds.put(key, it)
                                    }
                            // Text and logo colours for this backdrop are worked out now too
                            if (baked != null && BackdropContrast.measuredLevels(imageUrl) == null) {
                                BackdropContrast.storeLevels(
                                    imageUrl,
                                    measureBackdropContrast(
                                        context,
                                        baked.asAndroidBitmap(),
                                        imageUrl,
                                        headerArea,
                                        rowsArea,
                                        clockArea,
                                        contrastPercentile,
                                    ),
                                )
                            }
                        }
                    }
                    RegisterBackdropBaker(prebake)
                }
                // While focus is in the rows below a details page's buttons (see DetailRowsGroup)
                // the background fades over to a blurrier copy of itself, made once per background.
                // Tuning values, kept local so Live Edit picks them up
                val awayBlur = 0.02f // extra blur, as a share of the screen's width
                val awayBlurDuration = 500 // ms
                // Read through a state, so a new value from Live Edit reaches the content below
                // even where it would otherwise keep the old one
                val awayBlurShare by rememberUpdatedState(awayBlur)
                val awayBlurAmount by animateFloatAsState(
                    if (BackdropImageAway.away) 1f else 0f,
                    animationSpec = tween(awayBlurDuration),
                    label = "backdrop_background_blur",
                )
                Crossfade(
                    targetState = shownBackground.value,
                    animationSpec = tween(fadeIn.inWholeMilliseconds.toInt()),
                    label = "baked_backdrop_background",
                ) { image ->
                    if (image != null) {
                        // Grows or shrinks with the sharp image while its width changes, from the
                        // image's outer top corner, until the background made for the new width
                        // takes over
                        val bakedFor = bakedImageWidths[image] ?: imageWidth
                        val followImage =
                            Modifier.graphicsLayer {
                                // Never smaller than the screen: shrunk from its top corner it
                                // would leave a bare rectangle at the left and bottom
                                val resize = (shownImageWidth.value / bakedFor).coerceAtLeast(1f)
                                scaleX = resize
                                scaleY = resize
                                transformOrigin =
                                    TransformOrigin(
                                        if (isRtl) imageEdgeMargin / vw else 1f - imageEdgeMargin / vw,
                                        imageTopMargin / vh,
                                    )
                            }
                        Image(
                            bitmap = image,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize().then(followImage),
                        )
                        val blurRadius = (image.width * awayBlurShare).roundToInt()
                        val blurred by produceState<ImageBitmap?>(null, image, blurRadius) {
                            value =
                                if (blurRadius < 1) {
                                    null
                                } else {
                                    withContext(Dispatchers.Default) {
                                        val copy = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true)
                                        boxBlur(copy, blurRadius)
                                        copy.asImageBitmap()
                                    }
                                }
                        }
                        blurred?.let { blurredImage ->
                            if (awayBlurAmount > 0f) {
                                Image(
                                    bitmap = blurredImage,
                                    contentDescription = null,
                                    contentScale = ContentScale.FillBounds,
                                    alpha = awayBlurAmount,
                                    modifier = Modifier.fillMaxSize().then(followImage),
                                )
                            }
                        }
                    } else if (showGlows) {
                        // Until the first image is ready, show the plain glows
                        Box(modifier = Modifier.fillMaxSize().drawBehind(drawGlows))
                    }
                }
            } else {
                // Not baked: only the live glows (drawn above) and the vignettes. The tiles need baking
                Box(modifier = Modifier.fillMaxSize().drawBehind(drawVignette))
            }
            // The darkening that comes over the background while the backdrop changes. It sits under
            // the sharp image, so the image itself is not darkened
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            if (dip.value > 0f) drawRect(color = dipColor, alpha = dip.value.coerceIn(0f, 1f))
                        },
            )
            // How the sharp image gets out of the way of the rows below a details page's buttons
            // (see DetailRowsGroup). Tuning values, kept local so Live Edit picks them up
            val imageAwayDuration = 320 // ms
            val imageAwayLift = 0.05f // how far it moves up, as a share of its height
            // Read through a state when drawing, so a new value from Live Edit is used straight away
            val imageAwayLiftShare = rememberUpdatedState(imageAwayLift)
            val imageAway =
                animateFloatAsState(
                    if (BackdropImageAway.away) 1f else 0f,
                    animationSpec = tween(imageAwayDuration, easing = androidx.compose.animation.core.EaseOut),
                    label = "backdrop_image_away",
                )
            // When baked, the image changes together with the background (see above) and
            // crossfades from the previous one
            val sharpOriginal = if (bakeBackground) shownImageUrl.value else backdrop.imageUrl
            // The server's finished version (mirrored, moved and masked) when there is one; the
            // edge fades below are then left out. Without one the image is faded here as before
            val sharpMask =
                sharpOriginal?.let { url ->
                    masksByImage.get(url) ?: backdrop.mask?.takeIf { backdrop.imageUrl == url && !backdrop.colorsPending }
                }
            // Wide enough for the widest the image gets (the details page), so a change of
            // width does not load it again
            val maskedWidth = (ceil(screenWidthPx * 0.8f / 100f) * 100).toInt()
            val sharpSource = sharpMask?.imageUrl(maskedWidth) ?: sharpOriginal
            // A finished picture carries its own mask and any other gets the fades below, so one
            // kind never crossfades from the other: the old one would show with hard edges
            val loadedIsMasked = remember { BooleanArray(1) }
            val sameKind = remember(sharpSource) { loadedIsMasked[0] == (sharpMask != null) }
            AsyncImage(
                model =
                    ImageRequest
                        .Builder(LocalContext.current)
                        .data(sharpSource)
                        .memoryCacheKeyExtra("retry", imageRetry.intValue.toString())
                        .useExistingImageAsPlaceholder(sameKind && (bakeBackground || useExistingImageAsPlaceholder))
                        .transitionFactory(CrossFadeFactory(imageFade))
                        .build(),
                onSuccess = {
                    val loaded = it.result.request.data as? String
                    loadedIsMasked[0] = sharpMask != null
                    // Reported by the image's own URL, also when the finished version was shown
                    loadedImageUrl.value = if (loaded != null && loaded == sharpSource) sharpOriginal else loaded
                },
                onError = {
                    retryScope.launch {
                        delay(3_000)
                        if (imageRetry.intValue < 3) imageRetry.intValue++
                    }
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = -imageEdgeMargin, y = imageTopMargin)
                        .size(imageWidth, imageHeight)
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                            // The size it is on its way to (see shownImageWidth), from its outer top corner
                            val resize = shownImageWidth.value / imageWidth
                            scaleX = resize
                            scaleY = resize
                            transformOrigin = TransformOrigin(if (isRtl) 0f else 1f, 0f)
                            // Out of the way while focus is in the rows below a details page's
                            // buttons: faded out and moved up. Development switch, see BackdropDebug
                            alpha = if (BackdropDebug.hideImage) 0f else (1f - imageAway.value) * imageShown.value
                            translationY = -imageAway.value * size.height * imageAwayLiftShare.value
                        }.drawWithContent {
                            val start = if (isRtl) size.width else 0f
                            drawContent()
                            // The same vignette as on the background, continued over the image
                            val vignetteScreen = Size(screenWidthPx, screenHeightPx)
                            val vignetteOrigin =
                                Offset(
                                    if (isRtl) {
                                        imageEdgeMargin.toPx()
                                    } else {
                                        screenWidthPx - size.width - imageEdgeMargin.toPx()
                                    },
                                    imageTopMargin.toPx(),
                                )
                            if (sharpMask == null) {
                                // Darkens the empty parts of the box too; the fades below cut them away
                                vignette(vignetteScreen, vignetteOrigin, BlendMode.SrcAtop)
                            } else if (vignettes.isNotEmpty()) {
                                // The picture is already see-through where it fades, and Overlay
                                // would paint those parts dark, showing the box as a rectangle.
                                // So the same result is put together without touching the alpha:
                                // Overlay with black turns a colour c into max(0, 2c - 1). The
                                // picture keeps its share outside the vignette, and a copy with
                                // those colours adds the share inside it. Made for one vignette
                                // that uses Overlay, as sideShade does
                                vignette(vignetteScreen, vignetteOrigin, BlendMode.SrcAtop, force = BlendMode.DstOut)
                                val shaded =
                                    Paint().apply {
                                        blendMode = BlendMode.Plus
                                        colorFilter = ColorFilter.colorMatrix(OverlayBlack)
                                    }
                                drawContext.canvas.saveLayer(Rect(Offset.Zero, size), shaded)
                                drawContent()
                                vignette(vignetteScreen, vignetteOrigin, BlendMode.SrcAtop, force = BlendMode.DstIn)
                                drawContext.canvas.restore()
                            }

                            // The image's mask, written like CSS gradient stops: each line is
                            // "position to opacity", where position is the share of the way
                            // across (0f = 0%, 1f = 100%) and opacity is how visible the image is
                            // there (0f = invisible, 1f = solid). Add as many stops as you like,
                            // in order of position.
                            fun List<Pair<Float, Float>>.asMask() =
                                map { (position, opacity) -> position to Color.Black.copy(alpha = opacity) }
                                    .toTypedArray()

                            // The finished version from the server has its mask already. On wide
                            // screens there is a gap by the outer side (see FluidLayout.rightMargin)
                            // and the server fades that side as well, once it has made such a
                            // version. The usual one leaves it whole, so it is then faded here
                            if (sharpMask == null || (imageEdgeMargin > 0.dp && !sharpMask.outerSideFaded)) {
                                // Whether the image's edge facing the screen edge is one flat colour.
                                // The fades on that side are then much narrower, since the colour base
                                // already carries that colour onwards
                                val outerEdge = if (isRtl) ImageEdge.LEFT else ImageEdge.RIGHT
                                val flatOuterEdge =
                                    (if (bakeBackground) shownImageUrl.value else backdrop.imageUrl)
                                        ?.let { flatEdgesByImage.get(it) }
                                        ?.contains(outerEdge) == true
                                // Side fade, measured from the image's inner edge towards the screen edge
                                val horizontalFadeNormal =
                                    listOf(
                                        0f to 1f,
                                        0.94f to 1f,
                                        1f to 0f,
                                    )
                                // The same when that edge is flat
                                val horizontalFadeFlat =
                                    listOf(
                                        0f to 1f,
                                        0.999f to 1f,
                                        1f to 0f,
                                    )
                                val horizontalFade = if (flatOuterEdge) horizontalFadeFlat else horizontalFadeNormal
                                // Vertical fade, measured from the top of the image to the bottom
                                val verticalFade =
                                    listOf(
                                        0f to 1f,
                                        0.75f to 1f,
                                        1f to 0.7f,
                                        1f to 0f,
                                    )

                                drawRect(
                                    brush =
                                        Brush.horizontalGradient(
                                            colorStops = horizontalFade.asMask(),
                                            startX = start,
                                            endX = size.width - start,
                                        ),
                                    blendMode = BlendMode.DstIn,
                                )

                                // Rounded fade on the side facing the screen edge. Instead of a
                                // straight edge, the image fades out along a curve: an ellipse whose
                                // centre sits inside the image and whose far side reaches the image's
                                // edge. Stops are "position to opacity", from the centre (0f) out to
                                // the ellipse's rim (1f)
                                val edgeFade =
                                    listOf(
                                        0f to 1f,
                                        0.66f to 1f,
                                        0.88f to 0.2f,
                                        1f to 0f,
                                    )
                                // Centre of the curve, as shares of the image's width and height.
                                // Further from the edge = a wider, gentler curve
                                val edgeFadeCenterX = 0.7f
                                // The same when the image's edge facing the screen edge is one flat
                                // colour: closer to the edge = a much narrower fade, since the colour
                                // base already carries that colour onwards
                                val edgeFadeCenterXFlat = 0.9f
                                val edgeFadeCenterY = 0.35f
                                // Height of the curve relative to the image's height: lower = rounder
                                // (corners cut away more), higher = flatter (closer to a straight edge)
                                val edgeFadeHeight = 0.9f

                                val curveCenterX = if (flatOuterEdge) edgeFadeCenterXFlat else edgeFadeCenterX
                                val curveCenter =
                                    Offset(
                                        if (isRtl) size.width * (1f - curveCenterX) else size.width * curveCenterX,
                                        size.height * edgeFadeCenterY,
                                    )
                                // Horizontal reach: from the centre to the image's outer edge
                                val curveReach = if (isRtl) curveCenter.x else size.width - curveCenter.x
                                val curveStretch = (size.height * edgeFadeHeight / curveReach).coerceAtLeast(0.01f)
                                scale(scaleX = 1f, scaleY = curveStretch, pivot = curveCenter) {
                                    // Only the half of the image beyond the curve's centre is touched
                                    val top = curveCenter.y - curveCenter.y / curveStretch
                                    val bottom = curveCenter.y + (size.height - curveCenter.y) / curveStretch
                                    drawRect(
                                        brush =
                                            Brush.radialGradient(
                                                colorStops = edgeFade.asMask(),
                                                center = curveCenter,
                                                radius = curveReach,
                                            ),
                                        topLeft = Offset(if (isRtl) 0f else curveCenter.x, top),
                                        size = Size(curveReach, bottom - top),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                            if (sharpMask == null) {
                                // Rounded fade on the inner side, facing the rows and text: the same
                                // idea as the curve above, mirrored. An ellipse whose centre sits
                                // inside the image and whose far side reaches the image's inner edge.
                                // Stops are "position to opacity", from the centre (0f) out to the
                                // ellipse's rim (1f). Works together with horizontalFade: set that one's
                                // first stops to 1f to see this curve on its own
                                val innerFade =
                                    listOf(
                                        0f to 1f,
                                        0.3f to 1f,
                                        0.8f to 1f,
                                        1f to 0f,
                                    )
                                // Centre of the curve, as shares of the image's width and height,
                                // measured from the inner edge. Further from the edge = a wider,
                                // gentler curve
                                val innerFadeCenterX = 0.35f
                                val innerFadeCenterY = 0.4f
                                // Height of the curve relative to the image's height: lower = rounder
                                // (corners cut away more), higher = flatter (closer to a straight edge)
                                val innerFadeHeight = 0.8f

                                val innerCenter =
                                    Offset(
                                        if (isRtl) size.width * (1f - innerFadeCenterX) else size.width * innerFadeCenterX,
                                        size.height * innerFadeCenterY,
                                    )
                                // Horizontal reach: from the centre to the image's inner edge
                                val innerReach = (if (isRtl) size.width - innerCenter.x else innerCenter.x).coerceAtLeast(1f)
                                val innerStretch = (size.height * innerFadeHeight / innerReach).coerceAtLeast(0.01f)
                                scale(scaleX = 1f, scaleY = innerStretch, pivot = innerCenter) {
                                    // Only the part of the image between the inner edge and the
                                    // curve's centre is touched
                                    val top = innerCenter.y - innerCenter.y / innerStretch
                                    val bottom = innerCenter.y + (size.height - innerCenter.y) / innerStretch
                                    drawRect(
                                        brush =
                                            Brush.radialGradient(
                                                colorStops = innerFade.asMask(),
                                                center = innerCenter,
                                                radius = innerReach,
                                            ),
                                        topLeft = Offset(if (isRtl) innerCenter.x else 0f, top),
                                        size = Size(innerReach, bottom - top),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }

                                // Rounded fade along the bottom, the same idea turned on its side: an
                                // ellipse whose centre sits inside the image and whose lower rim
                                // reaches the image's bottom edge. Stops are "position to opacity",
                                // from the centre (0f) down to the rim (1f)
                                val bottomFade =
                                    listOf(
                                        0f to 1f,
                                        0.93f to 1f,
                                        1f to 0f,
                                    )
                                // Centre of the curve, as shares of the image's width and height.
                                // Further from the bottom = a taller, gentler fade
                                val bottomFadeCenterX = 0.59f
                                val bottomFadeCenterY = 0.55f
                                // Width of the curve relative to the image's width: lower = rounder
                                // (corners cut away more), higher = flatter (closer to a straight edge)
                                val bottomFadeWidth = 0.8f

                                val bottomCenter =
                                    Offset(
                                        if (isRtl) size.width * (1f - bottomFadeCenterX) else size.width * bottomFadeCenterX,
                                        size.height * bottomFadeCenterY,
                                    )
                                // Vertical reach: from the centre down to the image's bottom edge
                                val bottomReach = (size.height - bottomCenter.y).coerceAtLeast(1f)
                                val bottomStretch = (size.width * bottomFadeWidth / bottomReach).coerceAtLeast(0.01f)
                                scale(scaleX = bottomStretch, scaleY = 1f, pivot = bottomCenter) {
                                    // Only the part of the image below the curve's centre is touched
                                    val left = bottomCenter.x - bottomCenter.x / bottomStretch
                                    val right = bottomCenter.x + (size.width - bottomCenter.x) / bottomStretch
                                    drawRect(
                                        brush =
                                            Brush.radialGradient(
                                                colorStops = bottomFade.asMask(),
                                                center = bottomCenter,
                                                radius = bottomReach,
                                            ),
                                        topLeft = Offset(left, bottomCenter.y),
                                        size = Size(right - left, bottomReach),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                            // The page's own fade from its layout in the recipe, on top of the
                            // image's own mask (off in today's recipe)
                            drawPageMask(pageMask, Rect(Offset.Zero, size))
                            // Development switch, see BackdropDebug. Drawn after the masks so
                            // they cannot fade it
                            if (BackdropDebug.showFlatEdges) {
                                val shown = if (bakeBackground) shownImageUrl.value else backdrop.imageUrl
                                shown?.let { flatEdgesByImage.get(it) }?.let { drawFlatEdgeArrows(it) }
                            }
                        },
            )
            // Film grain over everything: the baked background and the sharp image
            FilmGrain(picture = if (bakeBackground) shownImageUrl.value else backdrop.imageUrl)
        }
    }
    // While the nav drawer is open the whole backdrop darkens, background and image together, so
    // the menu stands out. How dark: 0 = not at all, 1 = fully black
    val drawerDimDepth = 0.6f
    val drawerDim by animateFloatAsState(
        targetValue = if (drawerIsOpen) drawerDimDepth else 0f,
        animationSpec = tween(300),
        label = "drawerDim",
    )
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .drawBehind {
                    if (drawerDim > 0f) drawRect(color = Color.Black, alpha = drawerDim.coerceIn(0f, 1f))
                },
    )
}

/**
 * Film grain over everything drawn before it in the same box.
 * It has to be drawn at full screen resolution, so it is its own layer on top and
 * cannot be part of the small baked image
 *
 * @param picture the address of the picture under it; each new one gets fresh grain
 * @param strength 1 = as strong as usual, 0 = none
 */
@Composable
internal fun FilmGrain(
    picture: String?,
    modifier: Modifier = Modifier,
    strength: () -> Float = { 1f },
) {
    val grainOpacity = 0.3f // strength: 0 = none
    val grainSize = 0.28f // size of one grain in screen pixels: higher = coarser
    val grainContrast = 0.35f // range of greys: 0 = all neutral (no grain), 1 = black to white
    // how much the grain gathers into uneven patches: 0 = evenly fine, 1 = all patches
    val grainClumping = 0.45f
    val grainBlendMode = BlendMode.Softlight
    val grainBrush =
        remember(grainContrast, grainClumping) {
            ShaderBrush(
                ImageShader(
                    grainTile(grainContrast, grainClumping),
                    TileMode.Repeated,
                    TileMode.Repeated,
                ),
            )
        }
    // The pattern is moved to a new random position whenever a new backdrop arrives, so
    // each backdrop gets what looks like fresh grain at no extra cost
    val grainShift = remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(picture) {
        if (picture != null) {
            grainShift.value =
                Offset(
                    Random.nextFloat() * GRAIN_TILE_SIZE,
                    Random.nextFloat() * GRAIN_TILE_SIZE,
                )
        }
    }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .drawBehind {
                    val opacity = (grainOpacity * strength()).coerceIn(0f, 1f)
                    if (opacity > 0f) {
                        val grain = grainSize.coerceAtLeast(0.25f)
                        val shift = grainShift.value
                        scale(scaleX = grain, scaleY = grain, pivot = Offset.Zero) {
                            translate(left = -shift.x, top = -shift.y) {
                                drawRect(
                                    brush = grainBrush,
                                    topLeft = shift,
                                    size = Size(size.width / grain, size.height / grain),
                                    alpha = opacity,
                                    blendMode = grainBlendMode,
                                )
                            }
                        }
                    }
                },
    )
}

/**
 * A backdrop's [color] as a glow behind the picture, for a theme with this much glow
 */
internal fun glowColor(
    color: Color,
    themeGlow: Float,
): Color {
    // Strength of the colour glows behind the image: 1 = upstream's look, higher = more colour.
    // Kept local so Live Edit picks up changes
    // The theme scales this: full strength on Vivid, down to a fraction on Darkest
    val glowIntensity = 5.1f * themeGlow

    // Brightest a glow colour may be, 0 to 1 (1 = no cap). Brighter colours are darkened down
    // to this, keeping their hue and saturation, so a white or yellow poster cannot wash the
    // background out
    val glowMaxBrightness = 0.9f
    // Darkest a glow colour may be, 0 to 1 (0 = no cap). Darker colours are lifted up to this,
    // keeping their hue and saturation, so a near-black poster still gives a hint of colour
    val glowMinBrightness = 0.05f

    fun Color.capped(): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(toArgb(), hsv)
        // Pure black (from a black and white image) stays black
        if (hsv[1] == 0f && hsv[2] == 0f) return this
        val low = glowMinBrightness.coerceIn(0f, 1f)
        val high = glowMaxBrightness.coerceIn(low, 1f)
        val capped = hsv[2].coerceIn(low, high)
        if (capped == hsv[2]) return this
        hsv[2] = capped
        return Color(android.graphics.Color.HSVToColor(hsv)).copy(alpha = alpha)
    }
    if (!color.isSpecified) return color
    return color.capped().copy(alpha = (color.alpha * glowIntensity).coerceIn(0f, 1f))
}

/**
 * Paints the theme background and the colour glows (see [glowColor]) on top of it
 */
internal fun DrawScope.drawGlowBackground(
    baseColor: Color,
    glowPrimary: Color,
    glowSecondary: Color,
    glowTertiary: Color,
    isRtl: Boolean,
) {
    drawRect(color = baseColor)
    val start = if (isRtl) size.width else 0f
    val end = if (isRtl) 0f else size.width
    // Top Left (Vibrant/Muted)
    drawRect(
        brush =
            Brush.radialGradient(
                colors = listOf(glowSecondary, Color.Transparent),
                center = Offset(start, 0f),
                radius = size.width * 0.8f,
            ),
    )
    // Bottom Right (DarkVibrant/DarkMuted)
    drawRect(
        brush =
            Brush.radialGradient(
                colors = listOf(glowPrimary, Color.Transparent),
                center = Offset(end, size.height),
                radius = size.width * 0.8f,
            ),
    )
    // Top Right (Under Image - Vibrant/Bright)
    drawRect(
        brush =
            Brush.radialGradient(
                colors = listOf(glowTertiary, Color.Transparent),
                center = Offset(end, 0f),
                radius = size.width * 0.8f,
            ),
    )
}

// What BlendMode.Overlay with black does to a colour: c becomes 2c - 1, never below 0
private val OverlayBlack =
    ColorMatrix().apply {
        setToScale(2f, 2f, 2f, 1f)
        for (row in 0..2) this[row, 4] = -255f
    }

/**
 * One vignette: see the list of them in [Backdrop] for what the values mean
 */
private data class Vignette(
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
    val widthToHeight: Float,
    val stops: List<Pair<Float, Float>>,
    // How it blends with what is under it. SrcOver is normal; on the sharp image a normal
    // vignette only darkens the image itself
    val blendMode: BlendMode = BlendMode.SrcOver,
)

/**
 * Asks the backdrop to go black at once and fade the new one in over the black, for a short while:
 * long enough for a page that was just opened to get its backdrop in place
 */
object BackdropInstant {
    @Volatile
    private var until = 0L

    // Counts page openings, so the backdrop reacts to each one
    var requests by mutableIntStateOf(0)
        private set

    fun request(forMillis: Long = 3_000) {
        until = System.currentTimeMillis() + forMillis
        requests++
    }

    fun active(): Boolean = System.currentTimeMillis() < until
}
