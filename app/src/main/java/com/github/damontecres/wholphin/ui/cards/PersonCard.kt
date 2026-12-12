package com.github.damontecres.wholphin.ui.cards

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.Person
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.FontAwesome
import com.github.damontecres.wholphin.ui.PreviewTvSpec
import com.github.damontecres.wholphin.ui.enableMarquee
import com.github.damontecres.wholphin.ui.nav.BackdropContrast
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.WholphinTheme
import kotlinx.coroutines.delay
import org.jellyfin.sdk.model.UUID
import org.jellyfin.sdk.model.api.PersonKind

/**
 * A Card for a [Person] such as an actor or director
 */
@Composable
fun PersonCard(
    person: Person,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    showAppearances: Boolean = false,
) = PersonCard(
    name = person.name,
    role = person.role,
    imageUrl = person.imageUrl,
    favorite = person.favorite,
    appearances = if (showAppearances) person.appearances else 0,
    onClick = onClick,
    onLongClick = onLongClick,
    modifier = modifier,
    interactionSource = interactionSource,
)

@Composable
fun PersonCard(
    name: String?,
    role: String?,
    imageUrl: String?,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    // How many titles in the library the person is in; a badge shows it from 2 up
    appearances: Int = 0,
) {
    val hideOverlayDelay = 1_000L

    val focused by interactionSource.collectIsFocusedAsState()
    var focusedAfterDelay by remember { mutableStateOf(false) }

    if (focused) {
        LaunchedEffect(Unit) {
            delay(hideOverlayDelay)
            if (focused) {
                focusedAfterDelay = true
            } else {
                focusedAfterDelay = false
            }
        }
    } else {
        focusedAfterDelay = false
    }

    // Round photo on the left, name and role beside it
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier,
    ) {
        Box(modifier = Modifier.size(personPhotoSize)) {
            Card(
                modifier = Modifier.size(personPhotoSize),
                onClick = onClick,
                onLongClick = onLongClick,
                interactionSource = interactionSource,
                shape = CardDefaults.shape(CircleShape),
                scale = CardDefaults.scale(focusedScale = FOCUSED_PHOTO_SCALE),
                border =
                    CardDefaults.border(
                        focusedBorder =
                            Border(
                                border =
                                    BorderStroke(
                                        width = 3.dp,
                                        color = MaterialTheme.colorScheme.border,
                                    ),
                                shape = CircleShape,
                            ),
                    ),
                colors =
                    CardDefaults.colors(
                        containerColor = Color.Transparent,
                    ),
            ) {
                ItemCardImage(
                    type = ItemCardImageType.PERSON,
                    imageUrl = imageUrl,
                    name = name,
                    showOverlay = false,
                    // Shown as a badge beside the photo instead (below)
                    favorite = false,
                    watched = false,
                    unwatchedCount = -1,
                    numberOfVersions = -1,
                    watchedPercent = null,
                    useFallbackText = true,
                    contentScale = ContentScale.Crop,
                    fallback = {
                        Box(
                            modifier =
                                Modifier
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .fillMaxSize()
                                    .align(Alignment.Center),
                        ) {
                            Text(
                                text = stringResource(R.string.fa_user),
                                fontFamily = FontAwesome,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 24.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(AspectRatios.SQUARE)
                            .clip(CircleShape),
                )
            }
            // The badges grow with the focused photo and stay in front of it
            val badgeScale by animateFloatAsState(if (focused) FOCUSED_PHOTO_SCALE else 1f, label = "person_badges")
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .zIndex(1f)
                        .graphicsLayer {
                            scaleX = badgeScale
                            scaleY = badgeScale
                        },
            ) {
                // Bottom left: the heart for a favourite, then the number of titles
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.align(Alignment.BottomStart),
                ) {
                    if (favorite) {
                        PersonBadge(background = Color.White) {
                            FavoriteIndicator(fontSize = 9.sp)
                        }
                    }
                    if (appearances >= 2) {
                        PersonBadge(background = Color.Black) {
                            Text(
                                text = appearances.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = name ?: "",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = BackdropContrast.rowText(),
                modifier = Modifier.enableMarquee(focusedAfterDelay),
            )
            role?.let {
                Text(
                    text = role,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Normal,
                    color = BackdropContrast.rowText().copy(alpha = .75f),
                    modifier = Modifier.enableMarquee(focusedAfterDelay),
                )
            }
        }
    }
}

/** How much the focused photo grows; its badges grow as much */
private const val FOCUSED_PHOTO_SCALE = 1.1f

/**
 * A small round badge on a person's photo: the number of titles in the library they are in, or
 * the favourite heart
 */
@Composable
private fun PersonBadge(
    background: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Tuning value, kept local so Live Edit picks it up
    val badgeSize = 18.dp
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .defaultMinSize(minWidth = badgeSize, minHeight = badgeSize)
                .background(background, CircleShape)
                .padding(horizontal = Spacing.xs),
    ) {
        content()
    }
}

/** Size of the round photo on a person card */
val personPhotoSize = 50.dp

@PreviewTvSpec
@Composable
private fun PersonCardPreview() {
    WholphinTheme {
        PersonCard(
            person =
                Person(
                    id = UUID.randomUUID(),
                    name = "John Smith",
                    role = "Actor",
                    type = PersonKind.ACTOR,
                    imageUrl = null,
                    favorite = false,
                ),
            onClick = {},
            onLongClick = {},
            modifier = Modifier.width(personRowCardWidth),
        )
    }
}
