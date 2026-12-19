package com.github.damontecres.wholphin.ui.search

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.cards.BannerCardWithTitle
import com.github.damontecres.wholphin.ui.cards.ItemCardImageType
import com.github.damontecres.wholphin.ui.cards.PersonCard
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.cards.personRowCardWidth
import com.github.damontecres.wholphin.ui.cards.rememberImageUrl
import com.github.damontecres.wholphin.ui.detail.PersonPhoto
import com.github.damontecres.wholphin.ui.theme.Spacing
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import java.time.OffsetDateTime

@Composable
fun SearchPageCard(
    item: BaseItem?,
    type: BaseItemKind,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    people: List<SearchPerson> = emptyList(),
) {
    val context = LocalContext.current
    when (type) {
        BaseItemKind.EPISODE -> {
            BannerCardWithTitle(
                title = item?.title,
                subtitle = item?.subtitle,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                modifier = modifier.padding(horizontal = Spacing.sm),
                cardHeight = Cards.heightEpisode,
                imageOverlay = {
                    // Top right: the series logo can be bottom left on an episode's own picture, and
                    // the episode number is bottom right
                    if (people.isNotEmpty()) {
                        SearchPeopleStack(
                            people = people,
                            modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm),
                        )
                    }
                },
            )
        }

        BaseItemKind.MUSIC_ALBUM,
        BaseItemKind.MUSIC_ARTIST,
        BaseItemKind.AUDIO,
        -> {
            SeasonCard(
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                imageHeight = Cards.heightEpisode,
                aspectRatio = AspectRatios.SQUARE,
                showImageOverlay = true,
                modifier = modifier,
            )
        }

        BaseItemKind.PERSON -> {
            val imageUrlService = LocalImageUrlService.current
            val imageUrl =
                remember(item) {
                    imageUrlService.getItemImageUrl(
                        item,
                        ImageType.PRIMARY,
                    )
                }
            PersonCard(
                name = item?.name ?: "",
                role = null,
                imageUrl = imageUrl,
                favorite = item?.favorite ?: false,
                onClick = onClick,
                onLongClick = onLongClick,
                modifier = modifier.width(personRowCardWidth),
                // The black badge with how many titles in the library they are in, from 2 up
                appearances = item?.libraryAppearances ?: 0,
            )
        }

        BaseItemKind.TV_CHANNEL -> {
            SeasonCard(
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                imageHeight = Cards.HEIGHT_LIVE_TV.dp,
                showImageOverlay = true,
                aspectRatio = AspectRatios.WIDE,
                modifier = modifier,
            )
        }

        BaseItemKind.PROGRAM,
        BaseItemKind.TV_PROGRAM,
        BaseItemKind.LIVE_TV_PROGRAM,
        -> {
            val subtitle =
                remember(item) {
                    val startDate = item?.data?.startDate
                    val endDate = item?.data?.endDate
                    if (startDate != null && endDate != null) {
                        DateUtils.formatDateRange(
                            context,
                            startDate
                                .toInstant(OffsetDateTime.now().offset)
                                .epochSecond * 1000,
                            endDate
                                .toInstant(OffsetDateTime.now().offset)
                                .epochSecond * 1000,
                            DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY,
                        )
                    } else {
                        null
                    }
                }

            SeasonCard(
                type = ItemCardImageType.from(item?.type),
                title = item?.title,
                subtitle = subtitle,
                name = item?.name,
                imageUrl = rememberImageUrl(item, Cards.HEIGHT_LIVE_TV.dp, Dp.Unspecified),
                isFavorite = item?.data?.userData?.isFavorite ?: false,
                isPlayed = item?.data?.userData?.played ?: false,
                unplayedItemCount = item?.data?.userData?.unplayedItemCount ?: 0,
                playedPercentage = item?.data?.userData?.playedPercentage ?: 0.0,
                numberOfVersions = item?.data?.mediaSourceCount ?: 0,
                onClick = onClick,
                onLongClick = onLongClick,
                modifier = modifier,
                imageHeight = Cards.HEIGHT_LIVE_TV.dp,
                imageWidth = Dp.Unspecified,
                showImageOverlay = true,
                aspectRatio = AspectRatios.WIDE,
            )
        }

        else -> {
            SeasonCard(
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                imageHeight = Cards.height2x3,
                showImageOverlay = true,
                modifier = modifier,
                imageOverlay = {
                    if (people.isNotEmpty()) {
                        SearchPeopleStack(
                            people = people,
                            modifier = Modifier.align(Alignment.BottomStart).padding(Spacing.sm),
                        )
                    }
                },
            )
        }
    }
}

/**
 * The people of the search who are in a movie or show, as overlapping round photos (initials when
 * there is none), like the group cards of library connections. At most three, then "+N"
 */
@Composable
fun SearchPeopleStack(
    people: List<SearchPerson>,
    modifier: Modifier = Modifier,
) {
    val shown = people.take(MAX_STACKED_PEOPLE)
    val more = people.size - shown.size
    val ring = Color(0xFF2A2533)
    Row(
        horizontalArrangement = Arrangement.spacedBy((-8).dp),
        modifier = modifier,
    ) {
        shown.forEach { person ->
            PersonPhoto(
                imageUrl = person.imageUrl,
                name = person.name,
                shape = CircleShape,
                fontSize = 10.sp,
                modifier =
                    Modifier
                        .size(28.dp)
                        .border(2.dp, ring, CircleShape)
                        .clip(CircleShape),
            )
        }
        if (more > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(28.dp)
                        .border(2.dp, ring, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xFF6B6470)),
            ) {
                Text(
                    text = "+$more",
                    color = Color(0xFFEDECE8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private const val MAX_STACKED_PEOPLE = 3
