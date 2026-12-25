package com.github.damontecres.wholphin.ui.cards

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Scale
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.components.LogoContrast
import com.github.damontecres.wholphin.ui.components.LogoLanguage
import com.github.damontecres.wholphin.ui.components.LogoToneTransformation
import com.github.damontecres.wholphin.ui.theme.Spacing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageFormat
import org.jellyfin.sdk.model.api.ImageType
import timber.log.Timber
import java.util.UUID
import kotlin.math.hypot
import kotlin.time.Duration

/**
 * The item's logo (for an episode, its series' logo), scaled down in the bottom left corner of a
 * card whose picture says nothing about which title it is: a chapter image, or an episode's own
 * picture. Nothing when there is no logo
 */
@Composable
fun BoxScope.ChapterCardLogo(
    item: BaseItem,
    // The card's picture, so the logo can be inverted when that picture is light where the logo sits
    imageUrl: String? = null,
    modifier: Modifier = Modifier,
) {
    val imageUrlService = LocalImageUrlService.current
    val context = LocalContext.current
    // Which logo (owner, tag, image index): for an episode its series' logo. For a title in a
    // script most viewers can't read, one with readable Latin text is looked for among the logos,
    // and without one there is no logo
    val normalLogo: Triple<UUID, String?, Int?>? =
        remember(item.id) {
            if (item.type == BaseItemKind.EPISODE || item.type == BaseItemKind.SEASON) {
                val seriesId = item.data.parentLogoItemId
                val tag = item.data.parentLogoImageTag
                if (seriesId != null && tag != null) Triple(seriesId, tag, null) else null
            } else {
                item.data.imageTags
                    ?.get(ImageType.LOGO)
                    ?.let { Triple(item.id, it, null) }
            }
        }
    val needsCheck = remember(item.id) { LogoLanguage.shouldHideLogo(item) }
    val logoState by produceState(if (needsCheck) null else normalLogo, item.id) {
        value =
            if (needsCheck && normalLogo != null) {
                when (val index = imageUrlService.readableLogoIndex(item)) {
                    null -> null
                    0 -> normalLogo
                    else -> Triple(normalLogo.first, null, index)
                }
            } else {
                normalLogo
            }
    }
    val logo = logoState
    val partlyWatched = !item.played && item.playbackPosition > Duration.ZERO
    // The box's size in pixels, known after the first layout
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    // Asked from the server at the size it is drawn at, so the server (which scales with good
    // filtering) does the shrinking and the card draws it about 1:1, rather than the box shrinking
    // a much bigger picture itself, which looks jagged. Rounded up a little so cards of nearly
    // the same size share the server's copy. PNG keeps the edges and transparency sharp
    val request =
        remember(logo, boxSize) {
            if (logo == null || boxSize.width <= 0 || boxSize.height <= 0) {
                null
            } else {
                val width = roundUp(boxSize.width)
                val height = roundUp(boxSize.height)
                imageUrlService
                    .getItemImageUrl(
                        itemId = logo.first,
                        imageType = ImageType.LOGO,
                        tag = logo.second,
                        imageIndex = logo.third,
                        maxWidth = width,
                        maxHeight = height,
                        format = ImageFormat.PNG,
                    )?.let { url ->
                        ImageRequest
                            .Builder(context)
                            .data(url)
                            .size(width, height)
                            .scale(Scale.FIT)
                            .transformations(LogoToneTransformation(url))
                            .build()
                    }
            }
        }
    var error by remember(logo) { mutableStateOf(false) }
    // The logo's width to height, known once it has loaded. A wide logo, which the narrower limit
    // would keep small, gets the wider one; the box is made as wide as that, and other logos are
    // held to the narrower width inside it
    var logoAspect by remember(logo) { mutableStateOf<Float?>(null) }
    val narrowBoxAspect =
        if (boxSize.height > 0) boxSize.width * (LOGO_WIDTH_SHARE / LOGO_WIDE_WIDTH_SHARE) / boxSize.height else Float.MAX_VALUE
    val wide = logoAspect?.let { it > narrowBoxAspect } == true
    // Hidden for the moment before its shape is known, so it never jumps to its size
    val logoWidth = Modifier.fillMaxWidth(if (wide) 1f else LOGO_WIDTH_SHARE / LOGO_WIDE_WIDTH_SHARE)
    val logoModifier = logoWidth.graphicsLayer { if (logoAspect == null) alpha = 0f }
    // A monochrome logo is inverted where that gives it better contrast with the picture (see LogoContrast)
    val logoKey = request?.let { logoUrl -> (logoUrl.data as? String) }
    val tone = logoKey?.let(LogoContrast::get)
    // A monochrome logo is dark only where the picture is light all through (even its darker
    // fifth), and otherwise light, with the dark fade and a shadow behind it. So a busy picture
    // with some light parts gets a light logo, which the fade and shadow keep readable
    val darkSide = LogoContrast.cornerDarkLevel(imageUrl)
    val darkLogoWorks = darkSide != null && darkSide > DARK_LOGO_MIN_BACKDROP
    val mono = tone?.monochrome == true
    val filter =
        if (mono && tone != null && (tone.luminance < 0.5f) != darkLogoWorks) LogoContrast.invertFilter else null
    // The logo waits (at most a moment) until the picture's logo corner has been measured, so it
    // is drawn in the right colour from its first frame instead of switching afterwards
    val cornerKnown by produceState(imageUrl == null || LogoContrast.cornerLevel(imageUrl) != null, imageUrl) {
        if (!value) {
            withTimeoutOrNull(CORNER_WAIT_MS) { snapshotFlow { LogoContrast.cornerLevel(imageUrl) != null }.first { it } }
            value = true
        }
    }
    // Logged (tag CardLogo) so it can be seen why a card shows no logo
    LaunchedEffect(item.id, logo, error, cornerKnown, logoAspect, boxSize) {
        Timber
            .tag("CardLogo")
            .i(
                "logo for \"%s\" (%s): hasLogoImage=%s languageCheck=%s chosen=%s error=%s cornerKnown=%s box=%s aspect=%s shown=%s",
                item.title,
                item.type,
                normalLogo != null,
                needsCheck,
                logo != null,
                error,
                cornerKnown,
                boxSize,
                logoAspect,
                logo != null && !error && cornerKnown,
            )
    }
    if (logo == null || error || !cornerKnown) return
    // A dark fade up from the bottom of the card, behind the logo, for contrast. It is tilted: it
    // reaches higher on the left than on the right. For a logo that has colour in it, or a light
    // logo on a picture that is not light all through
    val coloured = tone?.monochrome == false
    // Fade and shadow behind a light logo (a coloured one, or a monochrome one on a busy picture)
    val lightOnFade = coloured || (mono && !darkLogoWorks)
    val needsShadow =
        if (mono) {
            !darkLogoWorks
        } else {
            LogoContrast.needsShadow(tone, imageUrl, CARD_FADE_DARKENING)
        }
    // A dark logo on a light picture gets a light fade in the picture's own light colour (a little
    // lightened), so it stands out from the busier parts, and no shadow
    val fadeColour: Color? =
        when {
            lightOnFade -> {
                Color.Black
            }

            mono && darkLogoWorks -> {
                LogoContrast.cornerColour(imageUrl)?.let { lerp(Color(it), Color.White, LIGHT_FADE_LIGHTEN) }
            }

            else -> {
                null
            }
        }
    if (fadeColour != null) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        // Dark from the bottom right corner's level, gone along a line that
                        // runs from CARD_FADE_LEFT_END of the height at the left edge to
                        // CARD_FADE_RIGHT_END at the right edge. The gradient runs across
                        // those lines, so they are its start and end
                        val tilt = size.height * (CARD_FADE_RIGHT_END - CARD_FADE_LEFT_END)
                        val norm = hypot(tilt, size.width)
                        val direction = Offset(tilt / norm, -size.width / norm)
                        val start = Offset(size.width, size.height)
                        val reach = (size.height * (1f - CARD_FADE_RIGHT_END)) * -direction.y
                        drawRect(
                            Brush.linearGradient(
                                colors = listOf(fadeColour.copy(alpha = CARD_FADE_ALPHA), Color.Transparent),
                                start = start,
                                end = start + direction * reach,
                            ),
                        )
                    },
        )
    }
    // The box the logo may fill; the logo is sized to fit inside it keeping its shape, and sits
    // in its bottom left corner, so wide and tall logos all rest on the same line
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier =
            modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = Spacing.sm + Spacing.xs,
                    // Partly watched (Continue watching): a little higher, clear of the progress bar
                    bottom = if (partlyWatched) Spacing.md + Spacing.xs else Spacing.sm + Spacing.xs,
                ).fillMaxWidth(LOGO_WIDE_WIDTH_SHARE)
                .fillMaxHeight(LOGO_HEIGHT_SHARE)
                .onSizeChanged { boxSize = it },
    ) {
        if (request != null) {
            // A soft dark shadow behind the logo, so a small or coloured logo stays readable on a
            // busy picture. It is the logo's own shape in black, blurred and a little lower, drawn
            // twice to make it stronger. Only where the logo is too close in brightness to the
            // picture behind it (see LogoContrast.needsShadow), and always behind a light monochrome logo
            if (needsShadow) {
                val shadowOffsetPx = with(LocalDensity.current) { SHADOW_OFFSET.toPx() }
                val shadowBlurPx = with(LocalDensity.current) { SHADOW_BLUR.toPx() }
                repeat(SHADOW_LAYERS) {
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                        filterQuality = FilterQuality.High,
                        colorFilter = ColorFilter.tint(Color.Black, BlendMode.SrcIn),
                        modifier =
                            logoWidth.graphicsLayer {
                                alpha = if (logoAspect == null) 0f else SHADOW_ALPHA
                                translationY = shadowOffsetPx
                                // Blurring needs Android 12; before that the shadow is a sharp copy
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    renderEffect = BlurEffect(shadowBlurPx, shadowBlurPx, TileMode.Decal)
                                }
                            },
                    )
                }
            }
            // No size of its own: it takes the logo's shape, scaled to fit the box
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                // Smooth scaling for the little that is left to scale
                filterQuality = FilterQuality.High,
                colorFilter = filter,
                onError = { error = true },
                onSuccess = {
                    val image = it.result.image
                    if (image.width > 0 && image.height > 0) logoAspect = image.width.toFloat() / image.height
                },
                modifier = logoModifier,
            )
        }
    }
}

// The dark fade at the bottom of a card with a logo: how dark it is at the bottom, and how far
// up it reaches at the card's left and right edges, as shares of the card's height from the top
// A dark logo is used only if the darker fifth of the picture where it sits is at least this
// light (relative luminance; a guess)
private const val DARK_LOGO_MIN_BACKDROP = 0.3f

private const val CARD_FADE_ALPHA = 0.85f

// How far the light fade's colour (the picture's lighter half) is mixed towards white
private const val LIGHT_FADE_LIGHTEN = 0.3f

// How much the fade takes off the brightness of the card's bottom left corner on average (a guess)
private const val CARD_FADE_DARKENING = 0.6f
private const val CARD_FADE_LEFT_END = 0.35f
private const val CARD_FADE_RIGHT_END = 0.65f

// The logo's shadow: how far down it is moved, how soft it is, how dark each copy is, how many copies
private val SHADOW_OFFSET = 1.5.dp
private val SHADOW_BLUR = 6.dp
private const val SHADOW_ALPHA = 0.7f
private const val SHADOW_LAYERS = 3

private fun roundUp(px: Int): Int = (px + LOGO_SIZE_STEP_PX - 1) / LOGO_SIZE_STEP_PX * LOGO_SIZE_STEP_PX

// Share of the card's width and height the logo may take at most
// Longest the logo waits for the corner measurement
private const val CORNER_WAIT_MS = 600L

// A wide logo may take this much of the card's width (the others LOGO_WIDTH_SHARE)
private const val LOGO_WIDE_WIDTH_SHARE = 0.6f
private const val LOGO_WIDTH_SHARE = 0.5f
private const val LOGO_HEIGHT_SHARE = 0.38f

// Logo sizes asked from the server are rounded up to a multiple of this
private const val LOGO_SIZE_STEP_PX = 8
