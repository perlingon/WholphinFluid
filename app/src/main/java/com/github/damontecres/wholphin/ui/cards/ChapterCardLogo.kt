package com.github.damontecres.wholphin.ui.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.theme.Spacing
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType

/**
 * The item's logo (for an episode, its series' logo), scaled down in the bottom left corner of a
 * card whose picture says nothing about which title it is: a chapter image, or an episode's own
 * picture. Nothing when there is no logo
 */
@Composable
fun BoxScope.ChapterCardLogo(
    item: BaseItem,
    modifier: Modifier = Modifier,
) {
    val imageUrlService = LocalImageUrlService.current
    val logoUrl =
        remember(item.id) {
            if (item.type == BaseItemKind.EPISODE || item.type == BaseItemKind.SEASON) {
                // The series' logo
                val seriesId = item.data.parentLogoItemId
                val tag = item.data.parentLogoImageTag
                if (seriesId != null && tag != null) {
                    imageUrlService.getItemImageUrl(
                        itemId = seriesId,
                        imageType = ImageType.LOGO,
                        tag = tag,
                        maxWidth = LOGO_MAX_WIDTH_PX,
                    )
                } else {
                    null
                }
            } else {
                item.data.imageTags?.get(ImageType.LOGO)?.let { tag ->
                    imageUrlService.getItemImageUrl(
                        itemId = item.id,
                        imageType = ImageType.LOGO,
                        tag = tag,
                        maxWidth = LOGO_MAX_WIDTH_PX,
                    )
                }
            }
        }
    var error by remember(logoUrl) { mutableStateOf(false) }
    if (logoUrl == null || error) return
    // The box the logo may fill; the logo is sized to fit inside it keeping its shape, and sits
    // in its bottom left corner, so wide and tall logos all rest on the same line
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier =
            modifier
                .align(Alignment.BottomStart)
                .then(
                    if (item.type == BaseItemKind.EPISODE) {
                        // Episode pictures: a little lower, further in and bigger than on movie cards
                        Modifier
                            .padding(start = Spacing.sm + Spacing.xs, bottom = Spacing.sm + Spacing.xs)
                            .fillMaxWidth(EPISODE_LOGO_WIDTH_SHARE)
                            .fillMaxHeight(EPISODE_LOGO_HEIGHT_SHARE)
                    } else {
                        // A little more room at the bottom, clear of the progress bar
                        Modifier
                            .padding(start = Spacing.sm, bottom = Spacing.md + Spacing.xs)
                            .fillMaxWidth(LOGO_WIDTH_SHARE)
                            .fillMaxHeight(LOGO_HEIGHT_SHARE)
                    },
                ),
    ) {
        // No size of its own: it takes the logo's shape, scaled down to fit the box
        AsyncImage(
            model = logoUrl,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            onError = { error = true },
        )
    }
}

// Share of the card's width and height the logo may take at most
private const val LOGO_WIDTH_SHARE = 0.45f
private const val LOGO_HEIGHT_SHARE = 0.34f
private const val EPISODE_LOGO_WIDTH_SHARE = 0.5f
private const val EPISODE_LOGO_HEIGHT_SHARE = 0.38f

// Logos are only shown small on cards, so there is no need to fetch them bigger
private const val LOGO_MAX_WIDTH_PX = 400
