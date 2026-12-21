package com.github.damontecres.wholphin.ui.detail.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.surfaceColorAtElevation
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.MediaInsights
import com.github.damontecres.wholphin.preferences.DisplayToggle
import com.github.damontecres.wholphin.ui.cards.ItemCardImage
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.components.Button
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.QuickDetailsText
import com.github.damontecres.wholphin.ui.components.bleedToScreenEnd
import com.github.damontecres.wholphin.ui.components.rememberQuickDetailsContentMap
import com.github.damontecres.wholphin.ui.formatDuration
import com.github.damontecres.wholphin.ui.formatTime
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.nav.BackdropContrast
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.roundMinutes
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.rowHeadline
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.LocalClock
import com.github.damontecres.wholphin.ui.util.LocalInterfaceCustomization
import com.github.damontecres.wholphin.util.ExceptionHandler
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.time.Duration

/**
 * The movie page's play button with its label always showing, and beside it the length (or the
 * time left) and when the film would end if started now
 */
@Composable
fun MoviePlayRow(
    resumePosition: Duration,
    runtime: Duration?,
    playOnClick: (Duration) -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    startPadding: Dp = HeaderUtils.startPadding,
    // Between the button and the time left
    timeGap: Dp = Spacing.md,
) {
    OnBackdropHeader {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(timeGap),
            modifier = modifier.padding(start = startPadding),
        ) {
            Button(
                onClick = { playOnClick(resumePosition) },
                onLongClick = onLongClick,
                contentPadding =
                    PaddingValues(start = Spacing.xs, end = Spacing.md, top = Spacing.xs, bottom = Spacing.xs),
                modifier = Modifier.onFocusChanged(onFocusChanged),
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    text = stringResource(if (resumePosition > Duration.ZERO) R.string.resume else R.string.play),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            val left = runtime?.let { it - resumePosition }?.takeIf { it > Duration.ZERO }
            if (left != null) {
                val context = LocalContext.current
                val resources = LocalResources.current
                val now by LocalClock.current.now
                Column {
                    // Above the end time: the time left when resumed, otherwise the length
                    Text(
                        text =
                            if (resumePosition > Duration.ZERO) {
                                resources.getString(R.string.time_left, resources.formatDuration(left.roundMinutes))
                            } else {
                                resources.formatDuration(left.roundMinutes)
                            },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            resources.getString(
                                R.string.ends_at,
                                formatTime(context, now.plusSeconds(left.inWholeSeconds)),
                            ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** One card in the insights row: a heading, a short text, and the full text for the dialog */
data class InsightCard(
    val heading: String,
    val text: String,
    val fullText: String,
    /** Shown in italics above the full text, such as the tagline above the plot */
    val lead: String? = null,
)

/**
 * The cards to show for a title's insights, in order: mood, heads-up, awards and trivia. Cards
 * without a text are left out. The consensus is shown beside the poster instead
 */
@Composable
fun rememberInsightCards(insights: MediaInsights?): List<InsightCard> {
    val resources = LocalResources.current
    return remember(insights, resources) {
        if (insights == null) return@remember emptyList()
        buildList {
            insights.mood?.let { mood ->
                // The full text adds the one-line consensus as its own paragraph
                val short = insights.consensusShort
                add(
                    InsightCard(
                        heading = insights.moodLabel ?: resources.getString(R.string.insights_mood),
                        text = mood,
                        fullText = if (short != null) "$mood\n\n$short" else mood,
                    ),
                )
            }
            insights.headsUp?.let {
                add(InsightCard(insights.headsUpLabel ?: resources.getString(R.string.insights_heads_up), it, it))
            }
            insights.awards?.let {
                add(InsightCard(insights.awardsLabel ?: resources.getString(R.string.insights_awards), it, it))
            }
            if (insights.trivia.isNotEmpty()) {
                add(
                    InsightCard(
                        heading = insights.triviaLabel ?: resources.getString(R.string.insights_trivia),
                        text = insights.trivia.first(),
                        // Wikipedia's texts are CC BY-SA, so the source is credited
                        fullText = insights.trivia.joinToString("\n\n") { "• $it" } + "\n\nSource: Wikipedia (CC BY-SA)",
                    ),
                )
            }
        }
    }
}

/**
 * The insights cards in a row that scrolls sideways. Clicking a card opens its full text
 */
@Composable
fun InsightsRow(
    cards: List<InsightCard>,
    onClick: (InsightCard) -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Tuning values, kept local so Live Edit picks them up
    val cardWidth = 256.dp
    // The focused card grows a little
    val focusedScale = 1.05f
    val textPadding = Spacing.md
    val cardShape = RoundedCornerShape(8.dp)
    val cardBackground =
        Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .48f), Color.Black.copy(alpha = .36f)))
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        // The first card lines up with the title; the rest scroll to the screen's edge
        // Top and bottom padding keep the focused, larger card from being cut off
        contentPadding =
            PaddingValues(
                start = HeaderUtils.startPadding,
                end = Spacing.md,
                top = Spacing.sm,
                bottom = Spacing.sm,
            ),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(cards) { card ->
            val interactionSource = remember { MutableInteractionSource() }
            val focused by interactionSource.collectIsFocusedAsState()
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.width(cardWidth),
            ) {
                OnBackdropHeader {
                    Text(
                        text = card.heading.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = { onClick(card) },
                    interactionSource = interactionSource,
                    shape = ClickableSurfaceDefaults.shape(cardShape),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White,
                            focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                            focusedContentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onFocusChanged(onFocusChanged),
                ) {
                    Text(
                        text = card.text,
                        style = MaterialTheme.typography.bodyMedium,
                        // Always two lines tall, so every card is the same size
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier
                                // Dark and see-through, a little lighter towards the right;
                                // the focused card turns light like the buttons
                                .ifElse(!focused, Modifier.background(cardBackground, cardShape))
                                .padding(textPadding)
                                .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * The full text of an insights card. Left and right move to the previous and next card, up and
 * down scroll a long text
 */
@Composable
fun InsightDialog(
    cards: List<InsightCard>,
    startIndex: Int,
    onDismissRequest: () -> Unit,
) {
    // Tuning values, kept local so Live Edit picks them up
    val dialogWidth = 600.dp
    val dialogMaxHeight = 400.dp
    val padding = Spacing.xl
    val scrollStep = 100f
    var index by remember(startIndex) { mutableIntStateOf(startIndex.coerceIn(0, (cards.size - 1).coerceAtLeast(0))) }
    val card = cards.getOrNull(index) ?: return
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(index) { scrollState.scrollTo(0) }
    LaunchedEffect(Unit) { focusRequester.tryRequestFocus() }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier =
                Modifier
                    .width(dialogWidth)
                    .heightIn(max = dialogMaxHeight)
                    .shadow(elevation = 8.dp, shape = RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp), RoundedCornerShape(8.dp))
                    .focusRequester(focusRequester)
                    .focusable()
                    .onKeyEvent {
                        if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (it.key) {
                            Key.DirectionLeft -> {
                                if (index > 0) index--
                                true
                            }

                            Key.DirectionRight -> {
                                if (index < cards.lastIndex) index++
                                true
                            }

                            Key.DirectionDown -> {
                                scope.launch(ExceptionHandler()) { scrollState.scrollBy(scrollStep) }
                                true
                            }

                            Key.DirectionUp -> {
                                scope.launch(ExceptionHandler()) { scrollState.scrollBy(-scrollStep) }
                                true
                            }

                            else -> {
                                false
                            }
                        }
                    }.padding(padding),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = card.heading.uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (cards.size > 1) {
                    // Where this card is among the others, with arrows where there are more
                    Text(
                        text =
                            (if (index > 0) "‹  " else "   ") + "${index + 1} / ${cards.size}" +
                                (if (index < cards.lastIndex) "  ›" else "   "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                modifier = Modifier.verticalScroll(scrollState),
            ) {
                card.lead?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = card.fullText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * The plot under the stream labels: three lines (or [maxLines]), and a click opens it in full
 */
@Composable
fun MovieOverview(
    overview: String,
    onClick: () -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = 3,
) {
    OnBackdropHeader {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            colors =
                ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    focusedContainerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = .4f),
                    focusedContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            modifier = modifier.onFocusChanged(onFocusChanged),
        ) {
            Text(
                text = overview,
                style = MaterialTheme.typography.titleSmall,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                // The text, not its focus background, lines up with the title
                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            )
        }
    }
}

/**
 * The poster with the critics' consensus beside it, and the movie's other buttons (restart,
 * watched, favourite, trailer, more) under the text
 */
@Composable
fun MovieConsensusCard(
    movie: BaseItem,
    insights: MediaInsights?,
    tagline: String?,
    buttons: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    // Beside the text, such as the other movies of the franchise
    side: (@Composable () -> Unit)? = null,
) {
    // Tuning values, kept local so Live Edit picks them up
    // How the room beside the poster is shared between the text and the side content
    val textWeight = 1.4f
    val sideWeight = 1f
    val posterWidth = 160.dp
    val posterHeight = 240.dp
    // Lines stay short enough to read comfortably
    val textMaxWidth = 584.dp
    val shape = RoundedCornerShape(8.dp)
    val density = LocalDensity.current
    val resources = LocalResources.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        modifier = modifier,
    ) {
        // The poster with the ratings under it (they are not in the details line on this page)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.width(posterWidth),
        ) {
            ItemCardImage(
                item = movie,
                name = movie.title,
                showOverlay = false,
                favorite = false,
                watched = false,
                unwatchedCount = -1,
                watchedPercent = null,
                numberOfVersions = -1,
                contentScale = ContentScale.Crop,
                fillHeight = with(density) { posterHeight.roundToPx() },
                modifier =
                    Modifier
                        .size(posterWidth, posterHeight)
                        .clip(shape),
            )
            PosterRatings(
                communityRating = movie.data.communityRating,
                criticRating = movie.data.criticRating,
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier =
                Modifier
                    .weight(if (side != null) textWeight else 1f, fill = side != null)
                    .widthIn(max = textMaxWidth),
        ) {
            tagline?.let {
                OnBackdropHeader {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Normal,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = Spacing.sm, bottom = Spacing.md),
                    )
                }
            }
            // Without Media Insights (no plugin, or nothing written for this title), the plot instead
            if (insights?.consensus == null) {
                (insights?.plotLong ?: movie.data.overview)?.let { plot ->
                    OnBackdropHeader {
                        Text(
                            text = plot,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            insights?.consensus?.let { consensus ->
                OnBackdropHeader {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(
                            // "Consensus", with the title's tag added after it when it has one
                            text =
                                listOfNotNull(
                                    resources.getString(R.string.insights_consensus),
                                    insights.consensusLabel?.let { consensusTagName(resources, it) },
                                ).joinToString(" – ")
                                    .uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            text = consensus,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            buttons()
        }
        if (side != null) {
            Box(modifier = Modifier.weight(sideWeight)) { side() }
        }
    }
}

/**
 * The movies of a franchise in a sideways carousel beside the consensus, in release order: a
 * heading and small posters that run to the edge
 */
@Composable
fun FranchiseCarousel(
    movies: List<BaseItem?>,
    onClick: (Int, BaseItem) -> Unit,
    onLongClick: (Int, BaseItem) -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    // Also used for a series' seasons
    // null leaves the heading out
    title: String? = stringResource(R.string.same_franchise),
    posterHeight: Dp = 126.dp,
    // Gap to the text beside it (on top of the row's own spacing); none when placed under it
    startGap: Dp = Spacing.md,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier.padding(start = startGap),
    ) {
        title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.rowHeadline,
                color = BackdropContrast.rowText(),
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            // Room for the focused card to grow
            contentPadding = PaddingValues(vertical = Spacing.sm, horizontal = Spacing.sm),
            modifier =
                Modifier
                    .fillMaxWidth()
                    // Runs to the screen's right edge, past the page's padding (and the shift below)
                    .bleedToScreenEnd(more = Spacing.sm)
                    .offset(x = -Spacing.sm)
                    .onFocusChanged(onFocusChanged),
        ) {
            itemsIndexed(movies) { index, item ->
                SeasonCard(
                    item = item,
                    onClick = { item?.let { onClick(index, it) } },
                    onLongClick = { item?.let { onLongClick(index, it) } },
                    imageHeight = posterHeight,
                    imageWidth = Dp.Unspecified,
                    showImageOverlay = true,
                )
            }
        }
    }
}

/**
 * The Media Insights tag (always English) in the app's language, or as it is when it isn't one of
 * the known tags
 */
fun consensusTagName(
    resources: android.content.res.Resources,
    tag: String,
): String =
    when (tag.lowercase()) {
        "a modern classic" -> resources.getString(R.string.insights_tag_modern_classic)
        "aged like fine wine" -> resources.getString(R.string.insights_tag_fine_wine)
        "a cult classic" -> resources.getString(R.string.insights_tag_cult_classic)
        "a mind-bender" -> resources.getString(R.string.insights_tag_mind_bender)
        "a hidden gem" -> resources.getString(R.string.insights_tag_hidden_gem)
        "cancelled too soon" -> resources.getString(R.string.insights_tag_cancelled_too_soon)
        else -> tag
    }

/**
 * The audience and critic ratings under a poster, a little larger than in the details line, with a
 * thin line between them. Shows only the ones that are set and switched on in the display settings
 */
@Composable
fun PosterRatings(
    communityRating: Float?,
    criticRating: Float?,
    modifier: Modifier = Modifier,
) {
    // Tuning values, kept local so Live Edit picks them up
    val textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    val dividerHeight = 20.dp
    val enabled = LocalInterfaceCustomization.current.enabledDisplayToggles
    val ratings =
        remember(communityRating, criticRating, enabled) {
            listOfNotNull(
                communityRating?.takeIf { DisplayToggle.COMMUNITY_RATING in enabled }?.let {
                    buildAnnotatedString {
                        append(String.format(Locale.getDefault(), "%.1f", it))
                        append(" ")
                        appendInlineContent(id = "star")
                    }
                },
                criticRating?.takeIf { DisplayToggle.CRITIC_RATING in enabled }?.let {
                    buildAnnotatedString {
                        append("${it.toInt()}%")
                        append(" ")
                        appendInlineContent(id = if (it >= 60f) "fresh" else "rotten")
                    }
                },
            )
        }
    if (ratings.isEmpty()) return
    val inlineContentMap = rememberQuickDetailsContentMap(textStyle)
    OnBackdropHeader {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier,
        ) {
            ratings.forEachIndexed { index, rating ->
                if (index > 0) {
                    Box(
                        modifier =
                            Modifier
                                .width(1.dp)
                                .height(dividerHeight)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)),
                    )
                }
                QuickDetailsText(rating, textStyle = textStyle, inlineContentMap = inlineContentMap)
            }
        }
    }
}
