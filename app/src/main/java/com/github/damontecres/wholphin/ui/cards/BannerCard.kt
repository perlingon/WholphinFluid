package com.github.damontecres.wholphin.ui.cards

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.core.graphics.ColorUtils
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.CardScale
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.AppColors
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.enableMarquee
import com.github.damontecres.wholphin.ui.joinNotBlank
import com.github.damontecres.wholphin.ui.nav.PrebakeBackdrop
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.util.LocalInterfaceCustomization
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import java.util.UUID
import kotlin.time.Duration

/**
 * Displays an image as a card. If no image is available, the name will be shown instead
 */
@Composable
fun BannerCard(
    name: String?,
    item: BaseItem?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerText: String? = null,
    cornerTextAlt: String? = null,
    played: Boolean = false,
    favorite: Boolean = false,
    playPercent: Double = 0.0,
    cardHeight: Dp = 120.dp,
    aspectRatio: Float = AspectRatios.WIDE,
    interactionSource: MutableInteractionSource? = null,
    imageType: ImageType = ImageType.PRIMARY,
    imageContentScale: ContentScale = ContentScale.FillBounds,
    useSeriesForPrimary: Boolean = true,
    dimAmount: Float = 0f,
    scale: CardScale = CardDefaults.scale(),
    numberOfVersions: Int = 0,
    imageOverlay: @Composable BoxScope.() -> Unit = {},
) {
    PrebakeBackdrop(item)
    val dimAlpha by animateFloatAsState(dimAmount, label = "cardDim")
    val prefs = LocalInterfaceCustomization.current
    val imageUrlService = LocalImageUrlService.current
    val density = LocalDensity.current
    val fillHeight =
        remember(cardHeight, density) {
            if (cardHeight.isSpecified) {
                with(density) {
                    cardHeight.roundToPx()
                }
            } else {
                null
            }
        }
    // An episode card showing the episode's own picture rather than the series' (see
    // ImageUrlService.getItemImageUrl)
    val showsEpisodeImage =
        item != null &&
            item.type == BaseItemKind.EPISODE &&
            !useSeriesForPrimary &&
            item.imageUrlOverride == null &&
            (imageType == ImageType.PRIMARY || imageType == ImageType.THUMB)
    // Where the page above shows the focused card's picture, an episode's card shows its season's
    // backdrop instead (the series' when the season has none), unless it is partly watched
    val seasonPicture =
        item != null &&
            showsEpisodeImage &&
            LocalEpisodeCardsShowSeason.current &&
            !(item.playbackPosition > Duration.ZERO && !item.played)
    // A wide movie or series card prefers the thumb; without one it shows the backdrop (see
    // ImageUrlService.getItemImageUrl), which gets the logo
    val wideTitleCard = item?.type == BaseItemKind.MOVIE || item?.type == BaseItemKind.SERIES
    val movieImageType =
        if (wideTitleCard && aspectRatio >= WIDE_CARD_RATIO && imageType == ImageType.PRIMARY) {
            ImageType.THUMB
        } else {
            imageType
        }
    val movieBackdrop =
        item != null &&
            wideTitleCard &&
            item.imageUrlOverride == null &&
            movieImageType == ImageType.THUMB &&
            item.data.imageTags?.get(ImageType.THUMB) == null &&
            !item.data.backdropImageTags.isNullOrEmpty()
    // A partly watched movie shows the image of the chapter it stopped in
    val cardImage =
        imageUrlService.rememberCardImageUrl(
            item = item,
            imageType = if (seasonPicture) ImageType.BACKDROP else movieImageType,
            fillWidth = null,
            fillHeight = fillHeight,
            useSeriesForPrimary = useSeriesForPrimary,
        )
    val imageUrl = cardImage.url
    var imageError by remember(imageUrl) { mutableStateOf(false) }
    // A backdrop with text in it (usually the title) needs no logo on top. Not known yet = null,
    // and the logo waits
    val backdropHasText by produceState<Boolean?>(null, item?.id, seasonPicture, movieBackdrop) {
        value =
            if ((seasonPicture || movieBackdrop) && item != null) {
                imageUrlService.cachedBackdropHasText(item) ?: imageUrlService.backdropHasText(item)
            } else {
                false
            }
    }

    // Stabilize callbacks to prevent AsyncImage from recomposing
    val currentOnClick by rememberUpdatedState(onClick)
    val inHeaderRow = LocalEpisodeCardsShowSeason.current
    val currentOnLongClick by rememberUpdatedState(onLongClick)

    val cardImageType = ItemCardImageType.from(item?.type)

    Card(
        border = cardFocusBorder(),
        modifier = modifier.size(cardHeight * aspectRatio, cardHeight),
        onClick = {
            if (inHeaderRow) item?.takeIf { it.type == BaseItemKind.SERIES }?.let { OpenedFromHeaderRow.seriesId = it.id }
            currentOnClick()
        },
        onLongClick = { currentOnLongClick() },
        interactionSource = interactionSource,
        scale = scale,
        colors =
            CardDefaults.colors(
//                containerColor = Color.Transparent,
            ),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize(),
//                    .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (!imageError && imageUrl != null) {
                val context = LocalContext.current
                AsyncImage(
                    model = remember(imageUrl, cardImage.crop) { croppedImageModel(context, imageUrl, cardImage.crop) },
                    contentDescription = null,
                    // A chapter image fills the card, cropped from the left (its right part stays)
                    contentScale = if (cardImage.isChapter) ContentScale.Crop else imageContentScale,
                    alignment = if (cardImage.isChapter) Alignment.CenterEnd else Alignment.Center,
                    onError = remember { { imageError = true } },
                    modifier = Modifier.fillMaxSize(),
                )
                // A chapter image or an episode's own picture doesn't say which title it is; nor
                // does a season or movie backdrop, unless it has the title in it
                if (item != null &&
                    (
                        cardImage.isChapter ||
                            (showsEpisodeImage && (!seasonPicture || backdropHasText == false)) ||
                            (movieBackdrop && backdropHasText == false)
                    )
                ) {
                    ChapterCardLogo(item)
                }
            } else if (!cardImage.pending) {
                Text(
                    text = name ?: "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .padding(Spacing.md)
                            .align(Alignment.Center),
                )
            }
            val noteArg = item?.cardNoteArg
            val noteInCorner = item?.cardNoteInCorner == true
            val note =
                item?.cardNote?.takeIf { !noteInCorner }?.let { res ->
                    noteArg?.let { stringResource(res, it) }
                        ?: stringResource(res)
                }
            if (played || cornerText != null || cornerTextAlt != null || note != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(Spacing.xs),
                ) {
                    if (played && (playPercent <= 0 || playPercent >= 100) && prefs.watchedIndicator.contains(cardImageType)) {
                        WatchedIcon(Modifier.size(24.dp))
                    }
                    val text =
                        if (note != null) {
                            note
                        } else if (item?.type == BaseItemKind.EPISODE) {
                            when {
                                prefs.seasonNum && prefs.episodeNum -> listOf(cornerTextAlt, cornerText).joinNotBlank(" ")
                                prefs.seasonNum -> cornerTextAlt
                                prefs.episodeNum -> cornerText
                                else -> null
                            }
                        } else if (prefs.unwatchedCount) {
                            // TODO this is based on episodeUnplayedCornerText
                            cornerText
                        } else {
                            null
                        }
                    if (text != null) {
                        // A note that says something is new stands out on the accent colour, with
                        // white text where it reads well enough, else black, a little heavier
                        val accent = note != null && item?.cardNoteAccent == true
                        // Other notes: white text on black
                        val inverted = note != null && !accent
                        val accentColor = MaterialTheme.colorScheme.primary
                        val accentText =
                            remember(accentColor) {
                                if (ColorUtils.calculateContrast(Color.White.toArgb(), accentColor.toArgb()) >= MIN_WHITE_CONTRAST) {
                                    Color.White
                                } else {
                                    Color.Black
                                }
                            }
                        Box(
                            modifier =
                                Modifier
                                    // A new-thing note lifts a little off the picture
                                    .then(if (accent) Modifier.shadow(2.dp, RoundedCornerShape(25)) else Modifier)
                                    .background(
                                        when {
                                            accent -> accentColor
                                            inverted -> Color.Black
                                            else -> AppColors.TransparentBlack50
                                        },
                                        shape = RoundedCornerShape(25),
                                    ),
                        ) {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (note != null) FontWeight.Medium else null,
                                color =
                                    when {
                                        accent -> accentText
                                        inverted -> Color.White
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                modifier = Modifier.padding(Spacing.xs),
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(Spacing.xs),
            ) {
                if (numberOfVersions > 1 && prefs.versionsIndicator) {
                    Box(
                        modifier =
                            Modifier
                                .background(
                                    AppColors.TransparentBlack50,
                                    shape = RoundedCornerShape(25),
                                ),
                    ) {
                        Text(
                            text = numberOfVersions.toString(),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
//                            fontSize = 16.sp,
                            modifier = Modifier.padding(Spacing.xs),
                        )
                    }
                }
                if (favorite && prefs.favoriteIndicator) {
                    FavoriteIndicator()
                }
            }
            val showProgress =
                remember(playPercent, prefs, cardImageType) {
                    val enabled = prefs.watchProgress.contains(cardImageType)
                    enabled && playPercent > 0 && playPercent < 100
                }
            if (showProgress) {
                PlayedPercentBar(
                    percent = playPercent,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
            imageOverlay()
            // Darkens the card, e.g. episodes that aren't focused
            if (dimAlpha > 0f) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = dimAlpha)),
                )
            }
        }
    }
}

@Composable
fun BannerCardWithTitle(
    title: String?,
    subtitle: String?,
    item: BaseItem?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerText: String? = null,
    cornerTextAlt: String? = null,
    played: Boolean = false,
    favorite: Boolean = false,
    playPercent: Double = 0.0,
    cardHeight: Dp = 120.dp,
    aspectRatio: Float = AspectRatios.WIDE,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    imageType: ImageType = ImageType.PRIMARY,
    imageContentScale: ContentScale = ContentScale.FillBounds,
    useSeriesForPrimary: Boolean = item?.useSeriesForPrimary ?: true,
    numberOfVersions: Int = 0,
    imageOverlay: @Composable BoxScope.() -> Unit = {},
) {
    val focused by interactionSource.collectIsFocusedAsState()
    val focusedAfterDelay by rememberFocusedAfterDelay(interactionSource)
    val aspectRationToUse = aspectRatio.coerceAtLeast(AspectRatios.MIN)
    val width = cardHeight * aspectRationToUse
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = modifier.width(width),
    ) {
        BannerCard(
            name = null,
            item = item,
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier,
            cornerText = cornerText,
            cornerTextAlt = cornerTextAlt,
            played = played,
            favorite = favorite,
            playPercent = playPercent,
            cardHeight = cardHeight,
            aspectRatio = aspectRatio,
            interactionSource = interactionSource,
            imageType = imageType,
            imageContentScale = imageContentScale,
            useSeriesForPrimary = useSeriesForPrimary,
            numberOfVersions = numberOfVersions,
            imageOverlay = imageOverlay,
        )
        SlidingCardText(focused) {
            Text(
                text = title ?: "",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.xs)
                        .enableMarquee(focusedAfterDelay),
            )
            Text(
                text = subtitle ?: "",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.xs)
                        .enableMarquee(focusedAfterDelay),
            )
        }
    }
}

/**
 * True in rows where the page above shows the focused card's picture with its title and logo (the
 * home page and the library pages): there an episode's card shows its season's backdrop, and the
 * page shows the episode's own picture (see ImageUrlService.getPageBackdropUrl)
 */
val LocalEpisodeCardsShowSeason = compositionLocalOf { false }

/**
 * The series whose card was just clicked in such a row: its page then starts on the series' own
 * backdrop rather than the season's
 */
object OpenedFromHeaderRow {
    @Volatile
    var seriesId: UUID? = null

    /** Whether [id] was opened from such a row; asks only once */
    fun take(id: UUID): Boolean = (seriesId == id).also { if (it) seriesId = null }
}

// Cards at least this wide for their height count as wide (16:9 is about 1.78)
private const val WIDE_CARD_RATIO = 1.5f

// White text on the accent colour from this contrast up (prefers white over the 4.5 text rule)
private const val MIN_WHITE_CONTRAST = 3.0
