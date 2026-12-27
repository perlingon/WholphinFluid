package com.github.damontecres.wholphin.ui.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.preferences.WatchedIndicatorType
import com.github.damontecres.wholphin.services.VerticalCrop
import com.github.damontecres.wholphin.ui.AppColors
import com.github.damontecres.wholphin.ui.FontAwesome
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.components.CornerLightTransformation
import com.github.damontecres.wholphin.ui.gt
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.logCoilError
import com.github.damontecres.wholphin.ui.nav.PrebakeBackdrop
import com.github.damontecres.wholphin.ui.nav.PrebakeCardLogoCorner
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.util.LocalInterfaceCustomization
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType

/**
 * Display an image for an item with optional overlay data
 *
 * This will fetch the image using fillWidth/fillHeight based on the layout size
 */
@Composable
fun ItemCardImage(
    item: BaseItem?,
    name: String?,
    showOverlay: Boolean,
    favorite: Boolean,
    watched: Boolean,
    unwatchedCount: Int,
    watchedPercent: Double?,
    numberOfVersions: Int,
    modifier: Modifier = Modifier,
    imageType: ImageType = ImageType.PRIMARY,
    useFallbackText: Boolean = true,
    contentScale: ContentScale = ContentScale.Fit,
    fillWidth: Int? = null,
    fillHeight: Int? = null,
    // Decode the image at the size the server sends rather than the card's size when first laid
    // out, for a card that grows (else it is decoded small and stretched)
    fullSize: Boolean = false,
) {
    PrebakeBackdrop(item)
    val imageUrlService = LocalImageUrlService.current
    val hasSize = fillWidth.gt(0) || fillHeight.gt(0)
    // A partly watched movie shows the image of the chapter it stopped in
    val cardImage =
        imageUrlService.rememberCardImageUrl(
            item = item?.takeIf { hasSize },
            imageType = imageType,
            fillWidth = fillWidth,
            fillHeight = fillHeight,
            useImageUrlOverride = false,
        )
    val imageUrl = cardImage.url
    ItemCardImage(
        type = ItemCardImageType.from(item?.type),
        imageUrl = imageUrl,
        name = name,
        showOverlay = showOverlay,
        favorite = favorite,
        watched = watched,
        unwatchedCount = unwatchedCount,
        watchedPercent = watchedPercent,
        numberOfVersions = numberOfVersions,
        modifier = modifier,
        useFallbackText = useFallbackText,
        // A chapter image fills the card, cropped from the left (its right part stays)
        contentScale = if (cardImage.isChapter) ContentScale.Crop else contentScale,
        alignment = if (cardImage.isChapter) Alignment.CenterEnd else Alignment.Center,
        fullSize = fullSize,
        // A chapter image doesn't say which title it is, so it gets the logo
        logoItem = item?.takeIf { cardImage.isChapter },
        crop = cardImage.crop,
        fallback =
            if (cardImage.pending) {
                {}
            } else {
                {
                    ItemCardImageFallback(
                        name = name,
                        useFallbackText = useFallbackText,
                        modifier = Modifier,
                    )
                }
            },
    )
}

@Composable
fun ItemCardImage(
    type: ItemCardImageType,
    imageUrl: String?,
    name: String?,
    showOverlay: Boolean,
    favorite: Boolean,
    watched: Boolean,
    unwatchedCount: Int,
    watchedPercent: Double?,
    numberOfVersions: Int,
    modifier: Modifier = Modifier,
    useFallbackText: Boolean = true,
    contentScale: ContentScale = ContentScale.Fit,
    // See the other ItemCardImage
    fullSize: Boolean = false,
    // Which part of the image stays when it is cropped
    alignment: Alignment = Alignment.Center,
    // Shows this item's logo in the bottom left corner over the image, see ChapterCardLogo
    logoItem: BaseItem? = null,
    // Part of the image to keep, see VerticalCropTransformation
    crop: VerticalCrop? = null,
    fallback: @Composable BoxScope.() -> Unit = {
        ItemCardImageFallback(
            name = name,
            useFallbackText = useFallbackText,
            modifier = Modifier,
        )
    },
) {
    var imageError by remember(imageUrl) { mutableStateOf(false) }
    Box(
        modifier = modifier,
    ) {
        if (!imageError && imageUrl.isNotNullOrBlank()) {
            val context = LocalContext.current
            AsyncImage(
                model =
                    if (fullSize) {
                        remember(imageUrl, crop, logoItem != null) {
                            ImageRequest
                                .Builder(context)
                                .data(imageUrl)
                                .size(Size.ORIGINAL)
                                .apply {
                                    val steps =
                                        listOfNotNull(
                                            crop?.let { VerticalCropTransformation(it) },
                                            if (logoItem != null) CornerLightTransformation(imageUrl) else null,
                                        )
                                    if (steps.isNotEmpty()) transformations(steps)
                                }.build()
                        }
                    } else {
                        remember(imageUrl, crop, logoItem != null) { croppedImageModel(context, imageUrl, crop, logoItem != null) }
                    },
                contentDescription = name,
                contentScale = contentScale,
                alignment = alignment,
                onError = {
                    logCoilError(imageUrl, it.result)
                    imageError = true
                },
                modifier =
                    Modifier
                        .fillMaxSize()
                        .align(Alignment.TopCenter)
                        .mirroredBackdrop(imageUrl),
            )
            if (logoItem != null) {
                PrebakeCardLogoCorner(imageUrl, crop)
                ChapterCardLogo(logoItem, imageUrl = imageUrl)
            }
        } else {
            fallback.invoke(this)
        }
        if (showOverlay) {
            ItemCardImageOverlay(
                type = type,
                favorite = favorite,
                watched = watched,
                unwatchedCount = unwatchedCount,
                watchedPercent = watchedPercent,
                numberOfVersions = numberOfVersions,
                modifier = Modifier,
            )
        }
    }
}

@Composable
fun BoxScope.ItemCardImageFallback(
    name: String?,
    useFallbackText: Boolean,
    modifier: Modifier = Modifier,
) {
    // TODO options for overriding fallback
    Box(
        modifier =
            modifier
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .fillMaxSize()
                .align(Alignment.TopCenter),
    ) {
        if (useFallbackText && name.isNotNullOrBlank()) {
            Text(
                text = name,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                modifier =
                    Modifier
                        .padding(Spacing.sm)
                        .align(Alignment.Center),
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.video_solid),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter =
                    ColorFilter.tint(
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        BlendMode.SrcIn,
                    ),
                modifier =
                    Modifier
                        .fillMaxSize(.4f)
                        .align(Alignment.Center),
            )
        }
    }
}

@Composable
fun ItemCardImageOverlay(
    type: ItemCardImageType,
    favorite: Boolean,
    watched: Boolean,
    unwatchedCount: Int,
    watchedPercent: Double?,
    numberOfVersions: Int,
    modifier: Modifier = Modifier,
) {
    val ic = LocalInterfaceCustomization.current
    Box(modifier = modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .padding(Spacing.xs),
        ) {
            if (numberOfVersions > 1 && ic.versionsIndicator) {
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
            if (favorite && ic.favoriteIndicator) {
                FavoriteIndicator()
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .padding(Spacing.xs)
                    .align(Alignment.TopEnd),
        ) {
            if (watched &&
                (watchedPercent == null || watchedPercent <= 0.0 || watchedPercent >= 100.0) &&
                ic.watchedIndicator.contains(type)
            ) {
                WatchedIcon(Modifier.size(24.dp))
            }
            if (unwatchedCount > 0 && ic.unwatchedCount) {
                CardBadge(unwatchedCount.toString())
            }
        }
        val showWatchProgress = ic.watchProgress.contains(type)
        if (watchedPercent != null && watchedPercent > 0 && watchedPercent < 100 && showWatchProgress) {
            PlayedPercentBar(
                percent = watchedPercent,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

@Composable
fun FavoriteIndicator(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 20.sp,
) = Text(
    color = colorResource(android.R.color.holo_red_light),
    text = stringResource(R.string.fa_heart),
    fontSize = fontSize,
    fontFamily = FontAwesome,
    modifier = modifier,
)

enum class ItemCardImageType {
    MOVIE,
    TV_SHOW,
    TV_SEASON,
    EPISODE,
    COLLECTION,
    PERSON,
    PLAYLIST,
    DISCOVER_MOVIE,
    DISCOVER_SERIES,
    UNKNOWN,
    ;

    companion object {
        fun from(type: BaseItemKind?): ItemCardImageType =
            when (type) {
                BaseItemKind.MOVIE -> MOVIE
                BaseItemKind.SERIES -> TV_SHOW
                BaseItemKind.SEASON -> TV_SEASON
                BaseItemKind.EPISODE -> EPISODE
                BaseItemKind.BOX_SET -> COLLECTION
                BaseItemKind.PERSON -> PERSON
                BaseItemKind.PLAYLIST -> PLAYLIST
                else -> UNKNOWN
            }

        fun from(type: SeerrItemType?): ItemCardImageType =
            when (type) {
                SeerrItemType.MOVIE -> DISCOVER_MOVIE
                SeerrItemType.TV -> DISCOVER_SERIES
                SeerrItemType.PERSON -> UNKNOWN
                SeerrItemType.UNKNOWN -> UNKNOWN
                null -> UNKNOWN
            }

        fun from(type: WatchedIndicatorType): ItemCardImageType =
            when (type) {
                WatchedIndicatorType.MOVIE -> MOVIE
                WatchedIndicatorType.TV_SHOW -> TV_SHOW
                WatchedIndicatorType.TV_SEASON -> TV_SEASON
                WatchedIndicatorType.EPISODE -> EPISODE
                WatchedIndicatorType.COLLECTION -> COLLECTION
                WatchedIndicatorType.PLAYLIST -> PLAYLIST
                WatchedIndicatorType.OTHER -> UNKNOWN
                WatchedIndicatorType.UNRECOGNIZED -> UNKNOWN
            }
    }
}
