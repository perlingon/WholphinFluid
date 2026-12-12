package com.github.damontecres.wholphin.ui.cards

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import org.jellyfin.sdk.model.api.ImageType
import kotlin.time.Duration

/**
 * The picture beside the play button on a detail page: for a video watched part way, the picture
 * of the chapter it stopped in (when the video has chapter pictures), else the item's own picture
 * ([fallbackType]); with no fallback type, nothing at all. Cropped to fit (callers size it 16:9,
 * so normally nothing is cut), keeping the right part of the picture
 */
@Composable
fun ResumeThumbnail(
    item: BaseItem,
    resume: Duration,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    fallbackType: ImageType? = ImageType.PRIMARY,
) {
    val density = LocalDensity.current
    val imageUrlService = LocalImageUrlService.current
    val widthPx = with(density) { width.roundToPx() }
    // The chapter it stopped in, unless that picture shows text; black bars cut away (see
    // ChapterImageAnalyzer)
    val chapterImage = imageUrlService.rememberStoppedInChapterImage(item, resume, fillWidth = widthPx)
    if (chapterImage.pending) {
        // Keeps its place while the picture is being checked
        Spacer(modifier.size(width, height))
        return
    }
    val imageUrl =
        remember(item.id, chapterImage, widthPx, fallbackType) {
            chapterImage.url
                ?: fallbackType?.let { imageUrlService.getItemImageUrl(item, it, fillWidth = widthPx) }
        }
    // No chapter picture and no other picture wanted
    if (imageUrl == null && fallbackType == null) return
    ItemCardImage(
        type = ItemCardImageType.from(item.type),
        imageUrl = imageUrl,
        name = item.name,
        showOverlay = true,
        favorite = false,
        watched = false,
        unwatchedCount = -1,
        watchedPercent = item.data.userData?.playedPercentage,
        numberOfVersions = -1,
        contentScale = ContentScale.Crop,
        crop = chapterImage.crop,
        alignment = Alignment.CenterEnd,
        modifier =
            modifier
                .size(width, height)
                .clip(RoundedCornerShape(3.dp)),
    )
}
