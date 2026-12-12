package com.github.damontecres.wholphin.ui.cards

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
import com.github.damontecres.wholphin.data.model.Chapter
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import org.jellyfin.sdk.model.api.ImageType
import kotlin.time.Duration

/**
 * The picture beside the play button on a detail page: for a video watched part way, the picture
 * of the chapter it stopped in (when the video has chapter pictures), else the item's own picture
 * ([fallbackType]); with no fallback type, nothing at all. Cropped to fit, keeping the left part
 * of the picture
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
    val imageUrl =
        remember(item.id, resume, widthPx, fallbackType) {
            val chapter =
                resume
                    .takeIf { it > Duration.ZERO }
                    ?.let { chapterAt(Chapter.fromDto(item.data), it) }
            if (chapter != null) {
                imageUrlService.getItemImageUrl(
                    itemId = chapter.itemId,
                    imageType = ImageType.CHAPTER,
                    tag = chapter.tag,
                    imageIndex = chapter.index,
                    fillWidth = widthPx,
                )
            } else {
                fallbackType?.let { imageUrlService.getItemImageUrl(item, it, fillWidth = widthPx) }
            }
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
        alignment = Alignment.CenterStart,
        modifier =
            modifier
                .size(width, height)
                .clip(RoundedCornerShape(3.dp)),
    )
}

/** The last chapter with a picture that starts at or before [position] */
private fun chapterAt(
    chapters: List<Chapter>,
    position: Duration,
): Chapter? = chapters.lastOrNull { it.tag != null && it.position <= position }
