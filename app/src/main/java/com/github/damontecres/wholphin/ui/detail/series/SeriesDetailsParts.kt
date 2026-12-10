package com.github.damontecres.wholphin.ui.detail.series

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.MediaInsights
import com.github.damontecres.wholphin.data.model.SeriesRenewal
import com.github.damontecres.wholphin.ui.cards.ItemCardImage
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.bleedToScreenEnd
import com.github.damontecres.wholphin.ui.detail.movie.MoviePlayRow
import com.github.damontecres.wholphin.ui.detail.movie.consensusTagName
import com.github.damontecres.wholphin.ui.formatDuration
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.roundMinutes
import com.github.damontecres.wholphin.ui.seasonEpisode
import com.github.damontecres.wholphin.ui.theme.Spacing
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// Episode card sizes: the usual card, and the larger focused or current one
private val EpisodeCardWidth = 198.dp
private val EpisodeCardLargeWidth = 320.dp
private val EpisodeCardLargeImageHeight = 171.dp

// The gold of the focused episode's frame
private val EpisodeFocusColor = Color(0xFFC9A24A)

/** "Episode 1 - Name" in a miniseries, "S1 E1 - Name" otherwise */
@Composable
fun episodeTitle(
    episode: BaseItem,
    miniseries: Boolean,
): String {
    val number =
        if (miniseries) {
            episode.data.indexNumber?.let { stringResource(R.string.episode_n, it) }
        } else {
            episode.data.seasonEpisode
        }
    return listOfNotNull(number, episode.name).joinToString(" - ")
}

/**
 * The episode to start or continue with, at the top of the series page: a heading, the episode's
 * picture, its number and name, and the play button with the time left and the end time
 */
@Composable
fun SeriesContinueBlock(
    episode: BaseItem,
    // Some of the series is watched, so the heading reads "Continue"
    started: Boolean,
    miniseries: Boolean,
    onPlay: () -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    playModifier: Modifier = Modifier,
) {
    // Tuning values, kept local so Live Edit picks them up
    val thumbWidth = 158.dp
    val thumbHeight = 89.dp
    val density = LocalDensity.current
    val resume = episode.resumeMs.milliseconds
    OnBackdropHeader {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = modifier.padding(start = HeaderUtils.startPadding),
        ) {
            Text(
                text = stringResource(if (started) R.string.continue_string else R.string.start_watching),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                ItemCardImage(
                    item = episode,
                    name = episode.name,
                    showOverlay = true,
                    favorite = false,
                    watched = false,
                    unwatchedCount = -1,
                    watchedPercent = episode.data.userData?.playedPercentage,
                    numberOfVersions = -1,
                    contentScale = ContentScale.Crop,
                    fillWidth = with(density) { thumbWidth.roundToPx() },
                    modifier =
                        Modifier
                            .size(thumbWidth, thumbHeight)
                            .clip(RoundedCornerShape(3.dp)),
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(
                        text = episodeTitle(episode, miniseries),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MoviePlayRow(
                        resumePosition = if (resume > Duration.ZERO) resume else Duration.ZERO,
                        runtime = episode.data.runTimeTicks?.let { (it / 10_000).milliseconds },
                        playOnClick = { onPlay() },
                        onFocusChanged = onFocusChanged,
                        startPadding = 0.dp,
                        modifier = playModifier,
                    )
                }
            }
        }
    }
}

/**
 * The tabs above a series' seasons: "Overview" first, then one per season. The tab with focus is
 * the chosen one
 */
@Composable
fun SeasonTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    // Right from the last tab moves focus here (the episodes below) instead of stopping
    afterLast: FocusRequester? = null,
) {
    // Tuning values, kept local so Live Edit picks them up
    val bandHeight = 61.dp
    val otherTabColor = Color(0xFFC6C6C8)
    val underlineColor = Color(0xFFEDECE8)
    // Where the first tab starts, its text level with the title
    val tabsStart = (HeaderUtils.startPadding - Spacing.lg).coerceAtLeast(0.dp)
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier =
            modifier
                .fillMaxWidth()
                .height(bandHeight)
                .onFocusChanged(onFocusChanged),
    ) {
        LazyRow(
            verticalAlignment = Alignment.Bottom,
            contentPadding = PaddingValues(start = tabsStart),
            modifier =
                Modifier
                    .fillMaxWidth()
                    // The tabs fade out towards both ends of the row, as the gradient in the design.
                    // On the left the fade ends where the first tab starts, so it never fades
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val leftEnd = (tabsStart.toPx() / size.width).coerceIn(0f, 0.5f)
                        drawRect(
                            brush =
                                Brush.horizontalGradient(
                                    0f to (if (leftEnd > 0f) Color.Transparent else Color.Black),
                                    leftEnd to Color.Black,
                                    0.76f to Color.Black,
                                    0.95f to Color.Transparent,
                                ),
                            blendMode = BlendMode.DstIn,
                        )
                    }.focusRestorer(),
        ) {
            itemsIndexed(labels) { index, label ->
                val active = index == selected
                Surface(
                    onClick = { onSelect(index) },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = Color.White.copy(alpha = .12f),
                            contentColor = if (active) underlineColor else otherTabColor,
                            focusedContentColor = Color.White,
                        ),
                    modifier =
                        Modifier
                            .onFocusChanged { if (it.isFocused && !active) onSelect(index) }
                            .focusProperties {
                                if (index == labels.lastIndex && afterLast != null) right = afterLast
                            },
                ) {
                    Column(
                        modifier =
                            Modifier
                                // The active tab has a white line along its bottom edge, the
                                // whole width of the tab
                                .drawBehind {
                                    if (active) {
                                        val line = 2.dp.toPx()
                                        drawRect(
                                            color = underlineColor,
                                            topLeft = Offset(0f, size.height - line),
                                            size = Size(size.width, line),
                                        )
                                    }
                                }.padding(
                                    start = Spacing.lg,
                                    end = Spacing.lg,
                                    top = if (active) Spacing.md else Spacing.sm,
                                    bottom = Spacing.sm,
                                ),
                    ) {
                        Text(
                            text = label,
                            style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A small poster of the series with its name, year, genre, length and rating beside it
 */
@Composable
fun SeriesInfoCard(
    series: BaseItem,
    // How many episodes (a miniseries) or seasons it has; null leaves the line out
    countText: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onFocusChanged: (FocusState) -> Unit = {},
) {
    // Tuning values, kept local so Live Edit picks them up
    val posterWidth = 75.dp
    val posterHeight = 112.dp
    val density = LocalDensity.current
    val dto = series.data
    val content =
        @Composable {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Bottom,
            ) {
                ItemCardImage(
                    item = series,
                    name = series.name,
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
                            .clip(RoundedCornerShape(4.dp)),
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = series.name ?: "",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val lines =
                        listOfNotNull(
                            listOfNotNull(dto.productionYear?.toString(), dto.genres?.firstOrNull())
                                .joinToString(" ")
                                .ifBlank { null },
                            countText,
                            listOfNotNull(
                                dto.officialRating,
                                dto.communityRating?.let { "★ " + String.format(java.util.Locale.getDefault(), "%.1f", it) },
                            ).joinToString(" ").ifBlank { null },
                        )
                    lines.forEach {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            colors =
                ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.White.copy(alpha = .12f),
                ),
            modifier = modifier.onFocusChanged(onFocusChanged),
        ) {
            Box(Modifier.padding(Spacing.sm)) { content() }
        }
    } else {
        Box(modifier) { content() }
    }
}

/**
 * An episode: its picture, then "1.  Name" and the length. With [growOnFocus] it grows when it
 * has focus, the picture framed in gold
 */
@Composable
fun SeriesEpisodeCard(
    episode: BaseItem?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    growOnFocus: Boolean = false,
    // Always shown large, such as the episode last chosen when focus is elsewhere
    current: Boolean = false,
    onFocusChanged: (FocusState) -> Unit = {},
) {
    val width = EpisodeCardWidth
    val imageHeight = 111.dp
    val largeWidth = EpisodeCardLargeWidth
    val largeImageHeight = EpisodeCardLargeImageHeight
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val large = growOnFocus && (focused || current)
    val spec = tween<Dp>(durationMillis = 250, easing = FastOutSlowInEasing)
    val cardWidth by animateDpAsState(if (large) largeWidth else width, spec, label = "episodeWidth")
    val cardImageHeight by animateDpAsState(if (large) largeImageHeight else imageHeight, spec, label = "episodeHeight")
    val density = LocalDensity.current
    val resources = LocalResources.current
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = interactionSource,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (growOnFocus) 1f else 1.05f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
            ),
        modifier = modifier.width(cardWidth).onFocusChanged(onFocusChanged),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            ItemCardImage(
                item = episode,
                name = episode?.name,
                showOverlay = true,
                favorite = false,
                watched = episode?.data?.userData?.played ?: false,
                unwatchedCount = -1,
                watchedPercent = episode?.data?.userData?.playedPercentage,
                numberOfVersions = -1,
                contentScale = ContentScale.Crop,
                fillWidth = with(density) { largeWidth.roundToPx() },
                modifier =
                    Modifier
                        .width(cardWidth)
                        .height(cardImageHeight)
                        .clip(shape)
                        .then(
                            if (focused) Modifier.border(2.dp, EpisodeFocusColor, shape) else Modifier,
                        ),
            )
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text =
                        listOfNotNull(episode?.data?.indexNumber?.let { "$it." }, episode?.name)
                            .joinToString("  "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                episode?.data?.runTimeTicks?.let { ticks ->
                    Text(
                        text = resources.formatDuration((ticks / 10_000).milliseconds.roundMinutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * A row of episodes that runs to the right edge of the screen, the cards lined up at the bottom
 * so a larger focused one grows upwards. [leading] comes first, such as the series' info card
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeriesEpisodeRow(
    episodes: List<BaseItem?>,
    onClick: (Int, BaseItem) -> Unit,
    onLongClick: (Int, BaseItem) -> Unit,
    onFocusEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier,
    growOnFocus: Boolean = false,
    currentIndex: Int = -1,
    leading: (@Composable () -> Unit)? = null,
) {
    // Tuning value, kept local so Live Edit picks it up: as tall as the large card with its
    // texts, so the row keeps its height while cards grow
    val growingRowHeight = 248.dp
    val density = LocalDensity.current
    val startPadding = HeaderUtils.startPadding
    // Room after the last episode, so it too can move to the left and the row visibly ends
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val endPadding = (screenWidth - startPadding - EpisodeCardLargeWidth).coerceAtLeast(Spacing.xl)
    val offset = if (leading != null) 1 else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex + offset).coerceAtLeast(0))
    val currentRequester = remember { FocusRequester() }
    // Moving right, the large card being left behind shrinks while the page scrolls, which pulls
    // everything after it to the left. The scroll leaves out that shrink, so the two movements
    // add up to one smooth glide instead of overshooting and snapping back
    val shrinkBefore = remember { BooleanArray(1) }
    // The focused episode sits as far left as it can, level with the title
    val leftAligned =
        remember(startPadding, density, growOnFocus) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float {
                    // Only for the scroll right after the focus moved: the row asks again once
                    // the cards have changed size, and then the shrink has already happened
                    val shrink =
                        if (growOnFocus && shrinkBefore[0]) {
                            shrinkBefore[0] = false
                            with(density) { (EpisodeCardLargeWidth - EpisodeCardWidth).toPx() }
                        } else {
                            0f
                        }
                    return offset - shrink - with(density) { startPadding.toPx() }
                }
            }
        }
    CompositionLocalProvider(LocalBringIntoViewSpec provides leftAligned) {
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.Bottom,
            contentPadding =
                PaddingValues(start = startPadding, end = endPadding, top = Spacing.sm, bottom = Spacing.sm),
            modifier =
                modifier
                    .bleedToScreenEnd()
                    .then(if (growOnFocus) Modifier.height(growingRowHeight) else Modifier)
                    // Focus coming in goes to the current episode
                    .focusRestorer(currentRequester),
        ) {
            if (leading != null) {
                // Lined up with the top of the episode cards' row
                item {
                    Box(
                        contentAlignment = Alignment.TopStart,
                        modifier = if (growOnFocus) Modifier.fillParentMaxHeight() else Modifier,
                    ) { leading() }
                }
            }
            itemsIndexed(episodes) { index, episode ->
                SeriesEpisodeCard(
                    episode = episode,
                    growOnFocus = growOnFocus,
                    current = index == currentIndex,
                    onClick = { episode?.let { onClick(index, it) } },
                    onLongClick = { episode?.let { onLongClick(index, it) } },
                    onFocusChanged = {
                        if (it.isFocused) {
                            // The large card so far is before this one, and is about to shrink
                            shrinkBefore[0] = currentIndex in 0 until index
                            onFocusEpisode(index)
                        }
                    },
                    modifier = if (index == currentIndex.coerceAtLeast(0)) Modifier.focusRequester(currentRequester) else Modifier,
                )
            }
        }
    }
}

/**
 * A text with a small heading above it, such as the critics' consensus or an episode's plot, and
 * buttons under it
 */
@Composable
fun SeriesTextBlock(
    heading: String?,
    text: String?,
    buttons: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    // Under the text, above the buttons, such as the renewal line
    below: (@Composable () -> Unit)? = null,
) {
    // Lines stay short enough to read comfortably
    val textMaxWidth = 584.dp
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier,
    ) {
        if (text != null) {
            OnBackdropHeader {
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.width(textMaxWidth),
                ) {
                    heading?.let {
                        Text(
                            text = it.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        below?.invoke()
        buttons()
    }
}

/** "Consensus", with the title's tag after it when it has one */
@Composable
fun consensusHeading(insights: MediaInsights?): String {
    val resources = LocalResources.current
    return listOfNotNull(
        resources.getString(R.string.insights_consensus),
        insights?.consensusLabel?.let { consensusTagName(resources, it) },
    ).joinToString(" – ")
}

/**
 * What is known about the next season, such as "Season 3 confirmed as final · Filmed mid 2026",
 * with where it was found in small, dimmer text under it
 */
@Composable
fun SeriesRenewalLine(
    renewal: SeriesRenewal,
    modifier: Modifier = Modifier,
) {
    val line = renewal.line ?: return
    OnBackdropHeader {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = modifier,
        ) {
            Text(
                text = line,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            renewal.sourceLabel?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .66f),
                )
            }
        }
    }
}
