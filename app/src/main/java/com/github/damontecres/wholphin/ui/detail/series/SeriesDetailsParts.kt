package com.github.damontecres.wholphin.ui.detail.series

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.github.damontecres.wholphin.ui.cards.ResumeThumbnail
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.components.bleedToScreenEnd
import com.github.damontecres.wholphin.ui.detail.movie.MoviePlayRow
import com.github.damontecres.wholphin.ui.detail.movie.consensusTagName
import com.github.damontecres.wholphin.ui.formatDuration
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.roundMinutes
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// Episode card sizes: the usual card, and the larger focused or current one
private val EpisodeCardWidth = 198.dp
private val EpisodeCardLargeWidth = 320.dp
private val EpisodeCardLargeImageHeight = 171.dp

// Width of the season list beside the episodes
// Wide enough for the chosen season's "Season 22" in its larger type
val SeasonListWidth = 112.dp

// The rating star's yellow, as in the quick details
private val RatingStarColor = Color(0xFFF5C417)

// The gold of the focused episode's frame
private val EpisodeFocusColor = Color(0xFFC9A24A)

/** "S3 · Episode 2 of 7 · Name", without the season in a miniseries */
@Composable
fun continueEpisodeTitle(
    episode: BaseItem,
    miniseries: Boolean,
    // How many episodes the episode's season has, when known
    episodesInSeason: Int?,
): String {
    val season =
        episode.data.parentIndexNumber
            ?.takeIf { !miniseries }
            ?.let { "S$it" }
    val number =
        episode.data.indexNumber?.let { n ->
            episodesInSeason
                ?.takeIf { it >= n }
                ?.let { stringResource(R.string.episode_n_of_m, n, it) }
                ?: stringResource(R.string.episode_n, n)
        }
    return listOfNotNull(season, number, episode.name).joinToString(" · ")
}

/**
 * The episode to start or continue with, at the top of the series page: a heading ("Start
 * watching", "Continue watching" or "Next episode"), the episode's picture (only once started),
 * its number and name, and the play button with the time left and the end time
 */
@Composable
fun SeriesContinueBlock(
    episode: BaseItem,
    // Some of the series is watched: the picture shows, and the heading reads "Next episode"
    started: Boolean,
    // Every aired episode is watched and the season is still on the air: the episode is the
    // latest one, and the heading reads "Latest episode"
    caughtUp: Boolean = false,
    miniseries: Boolean,
    // How many episodes the episode's season has, for "Episode 2 of 7"
    episodesInSeason: Int?,
    onPlay: () -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    playModifier: Modifier = Modifier,
) {
    // Tuning values, kept local so Live Edit picks them up
    // As tall as the episode's name and the play row beside it, measured; a guess until then
    var thumbHeight by remember { mutableStateOf(70.dp) }
    // 16:9, so the picture is shown whole
    val thumbWidth = thumbHeight * 16f / 9f
    val density = LocalDensity.current
    val resume = episode.resumeMs.milliseconds
    val heading =
        when {
            !started -> R.string.start_watching
            resume > Duration.ZERO -> R.string.continue_watching
            caughtUp -> R.string.latest_episode_heading
            else -> R.string.next_episode_heading
        }
    OnBackdropHeader {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = modifier.padding(start = HeaderUtils.startPadding),
        ) {
            Text(
                text = stringResource(heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Only once started: the first episode's picture could give away what happens
                if (started) {
                    // For an episode watched part way, the picture of the chapter it stopped in
                    ResumeThumbnail(
                        item = episode,
                        resume = resume,
                        width = thumbWidth,
                        height = thumbHeight,
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm + Spacing.xs),
                    modifier =
                        Modifier.onSizeChanged {
                            val height = with(density) { it.height.toDp() }
                            if (height > 0.dp) thumbHeight = height
                        },
                ) {
                    Text(
                        text = continueEpisodeTitle(episode, miniseries, episodesInSeason),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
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
 * The row above the episodes: the series' logo (or name), small, then the tabs "Episodes" and
 * "Overview". The tab with focus is the chosen one
 */
@Composable
fun SeriesSectionTabs(
    series: BaseItem,
    showLogo: Boolean,
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    // After the tabs, such as "13 episodes" when there is no season list
    trailingText: String? = null,
    // Down from a tab moves focus here, such as the episodes
    down: FocusRequester? = null,
    // One per tab, so the page can send focus to a given tab (such as up from an episode)
    tabRequesters: List<FocusRequester> = remember(labels.size) { List(labels.size) { FocusRequester() } },
    // Moving down into the tabs from above focuses this tab, whichever tab is chosen
    enterFromAbove: Int? = null,
) {
    // Tuning values, kept local so Live Edit picks them up
    val bandHeight = 61.dp
    // Coming into the tabs, by moving or by a focus request on the whole row, focus goes to the
    // chosen tab, not the one that happens to be nearest or first
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier =
            modifier
                .height(bandHeight)
                .onFocusChanged(onFocusChanged)
                // Before focusGroup, so the properties belong to the group itself (after it they
                // only reached the tabs, and moving in landed on the nearest tab)
                .focusProperties {
                    onEnter = {
                        val target =
                            enterFromAbove?.takeIf { requestedFocusDirection == FocusDirection.Down }
                                ?: selected
                        tabRequesters.getOrNull(target)?.tryRequestFocus()
                    }
                }.focusGroup(),
    ) {
        TitleOrLogo(
            item = series,
            showLogo = showLogo,
            logoMaxWidth = 107.dp,
            logoMaxHeight = 45.dp,
            small = true,
        )
        SectionTabStrip(
            labels = labels,
            selected = selected,
            onSelect = onSelect,
            tabRequesters = tabRequesters,
            down = down,
            trailingText = trailingText,
        )
    }
}

/**
 * Tabs with a line under the chosen one, such as "Episodes" and "Overview" on a series page or
 * "Movies (12)" and "TV shows (3)" on a person page. The tab with focus is the chosen one
 */
@Composable
fun SectionTabStrip(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    tabRequesters: List<FocusRequester>,
    modifier: Modifier = Modifier,
    down: FocusRequester? = null,
    trailingText: String? = null,
) {
    // Tuning values, kept local so Live Edit picks them up
    val otherTabColor = Color(0xFFC6C6C8)
    val underlineColor = Color(0xFFEDECE8)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        labels.forEachIndexed { index, label ->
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
                        .focusRequester(tabRequesters[index])
                        .onFocusChanged { if (it.isFocused && !active) onSelect(index) }
                        .focusProperties { if (down != null) this.down = down },
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    modifier =
                        Modifier
                            // The chosen tab has a white line along its bottom edge
                            .drawBehind {
                                if (active) {
                                    val line = 2.dp.toPx()
                                    drawRect(
                                        color = underlineColor,
                                        topLeft = Offset(0f, size.height - line),
                                        size = Size(size.width, line),
                                    )
                                }
                            }.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                )
            }
        }
        trailingText?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.titleSmall,
                color = otherTabColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            )
        }
    }
}

/**
 * The seasons, one under the other, beside the episodes. The chosen one is larger, with its
 * episode count, and has a thick white line on its right; the others a thin grey one. The season
 * with focus is the chosen one. The list fades out at an end where there are more seasons
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeasonList(
    labels: List<String>,
    selected: Int,
    // Under the chosen season's name, such as "12 episodes"
    selectedDetail: String?,
    onSelect: (Int) -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    // Right from a season moves focus here, the episodes
    toEpisodes: FocusRequester,
    modifier: Modifier = Modifier,
    // Down from the last season moves focus here, such as the cast
    belowLast: FocusRequester? = null,
    // The season being watched now, marked with a dot to the left of its name; -1 for none
    watching: Int = -1,
) {
    // Tuning values, kept local so Live Edit picks them up
    val listWidth = SeasonListWidth
    // The list's height in the design; the alpha mask's stops below are measured on it
    val maxHeight = 418.dp
    val otherColor = Color(0xFFC6C6C8)
    // The alpha mask's top fade: how visible the very top is, and where it is fully visible
    val topFadeAlpha = 0.74f
    val topFadeEnd = 0.1f
    // Space inside each season: at the left, and above and below a season that is not chosen
    val itemStartPadding = Spacing.sm + Spacing.xs
    // The dot by the season being watched, in the room left of the name
    val watchingDotSize = 6.dp
    val otherVerticalPadding = Spacing.sm + Spacing.xs
    val activeColor = Color(0xFFEDECE8)
    // The chosen season always sits second from the top (first at the start of the list), so the
    // season before it shows too. The list itself decides this: moving focus does not scroll it
    val seasonsAbove = 1
    // A long list gets room below its end, so the last season can come up out of the fade and
    // the list ends with this many seasons above it. endSpace is an estimate: the list's height
    // less four seasons and the larger chosen one
    val longListFrom = 7
    val rowsAboveLast = 4
    val endSpace = 178.dp
    val longList = labels.size >= longListFrom

    fun scrollTarget(index: Int) =
        (index - seasonsAbove)
            .let { if (longList) it.coerceAtMost(labels.size - 1 - rowsAboveLast) else it }
            .coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = scrollTarget(selected))
    val selectedRequester = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        if (selected < 0) return@LaunchedEffect
        val target = scrollTarget(selected)
        // While moving through the list it glides, otherwise it is there at once
        if (hasFocus) listState.animateScrollToItem(target) else listState.scrollToItem(target)
    }
    // Back while in the list goes to the season being watched, when another is chosen
    val scope = rememberCoroutineScope()
    BackHandler(enabled = hasFocus && watching in labels.indices && selected != watching) {
        onSelect(watching)
        scope.launch {
            listState.scrollToItem(scrollTarget(watching))
            // Once its card is the chosen one, with the focus requester on it
            withFrameNanos { }
            selectedRequester.tryRequestFocus()
        }
    }
    val noScroll =
        remember {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float = 0f
            }
        }
    CompositionLocalProvider(LocalBringIntoViewSpec provides noScroll) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = if (longList) endSpace else 0.dp),
            modifier =
                modifier
                    .width(listWidth)
                    .heightIn(max = maxHeight)
                    .onFocusChanged {
                        hasFocus = it.hasFocus
                        onFocusChanged(it)
                    }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // The design's alpha mask: a short fade in at the top, full from just below
                        // it to the middle, then a long fade out towards the bottom. Measured on the
                        // full list height, so a shorter list keeps the same fade at the top
                        drawRect(
                            brush =
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = topFadeAlpha),
                                    topFadeEnd to Color.Black,
                                    0.49f to Color.Black,
                                    0.969f to Color.Transparent,
                                    1f to Color.Transparent,
                                    startY = 0f,
                                    endY = maxHeight.toPx(),
                                ),
                            blendMode = BlendMode.DstIn,
                        )
                    }.focusRestorer(selectedRequester),
        ) {
            itemsIndexed(labels) { index, label ->
                val active = index == selected
                Surface(
                    onClick = { onSelect(index) },
                    shape = ClickableSurfaceDefaults.shape(RectangleShape),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = Color.White.copy(alpha = .12f),
                            contentColor = if (active) activeColor else otherColor,
                            focusedContentColor = Color.White,
                        ),
                    modifier =
                        Modifier
                            // Room above and below the chosen season
                            .padding(vertical = if (active) Spacing.sm else 0.dp)
                            .fillMaxWidth()
                            .then(if (active) Modifier.focusRequester(selectedRequester) else Modifier)
                            .onFocusChanged { if (it.isFocused && !active) onSelect(index) }
                            .focusProperties {
                                right = toEpisodes
                                if (index == labels.lastIndex && belowLast != null) down = belowLast
                            },
                ) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                // The line on the right: thick and white for the chosen season
                                .drawBehind {
                                    val line = (if (active) 4.dp else 1.dp).toPx()
                                    drawRect(
                                        color = if (active) activeColor else otherColor.copy(alpha = .5f),
                                        topLeft = Offset(size.width - line, 0f),
                                        size = Size(line, size.height),
                                    )
                                }.padding(
                                    start = itemStartPadding,
                                    end = Spacing.sm + 4.dp,
                                    top = if (active) Spacing.sm else otherVerticalPadding,
                                    bottom = if (active) Spacing.sm else otherVerticalPadding,
                                ),
                    ) {
                        Text(
                            text = label,
                            style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                if (index == watching) {
                                    Modifier.drawBehind {
                                        // Centred in the room left of the name, level with it
                                        drawCircle(
                                            color = activeColor,
                                            radius = watchingDotSize.toPx() / 2,
                                            center = Offset(-itemStartPadding.toPx() / 2, size.height / 2),
                                        )
                                    }
                                } else {
                                    Modifier
                                },
                        )
                        if (active && selectedDetail != null) {
                            Text(
                                text = selectedDetail,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The series' poster with its name, year, number of seasons, age rating, score and genre beside it
 */
@Composable
fun SeriesPosterInfo(
    series: BaseItem,
    // Such as "3 seasons"; null leaves the line out
    countText: String?,
    modifier: Modifier = Modifier,
) {
    // Tuning values, kept local so Live Edit picks them up
    val posterWidth = 113.dp
    val posterHeight = 169.dp
    val textWidth = 116.dp
    val density = LocalDensity.current
    val dto = series.data
    OnBackdropHeader {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.Top,
            modifier = modifier,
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
                        .clip(RoundedCornerShape(8.dp)),
            )
            Column(modifier = Modifier.width(textWidth)) {
                Text(
                    text = series.name ?: "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                dto.productionYear?.let { DetailLine(it.toString()) }
                // A gap, then the rest
                Spacer(Modifier.height(Spacing.md))
                countText?.let { DetailLine(it) }
                listOfNotNull(
                    dto.officialRating,
                    dto.communityRating?.let { "★ " + String.format(java.util.Locale.getDefault(), "%.1f", it) },
                ).joinToString("  ")
                    .ifBlank { null }
                    ?.let { DetailLine(it) }
                dto.genres?.firstOrNull()?.let { DetailLine(it) }
            }
        }
    }
}

@Composable
private fun DetailLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

// From this many days away, how soon an episode airs is told in weeks
private const val WEEKS_FROM_DAYS = 14

/**
 * How soon an episode still to air airs, for its card's picture: "Airs today", "Airs tomorrow",
 * "Airs in 3 days" or, from [WEEKS_FROM_DAYS] days on, "Airs in 3 weeks"; "Date not announced"
 * without a date
 */
@Composable
fun upcomingCountdownText(episode: BaseItem): String {
    val date = episode.data.premiereDate ?: return stringResource(R.string.air_date_unknown)
    val days = ChronoUnit.DAYS.between(LocalDate.now(), date.toLocalDate()).toInt()
    return when {
        days <= 0 -> stringResource(R.string.airs_today)

        days == 1 -> stringResource(R.string.airs_tomorrow)

        days < WEEKS_FROM_DAYS -> LocalResources.current.getQuantityString(R.plurals.airs_in_days, days, days)

        // Further off in whole weeks, rounded: 17 days is "in 2 weeks", 18 "in 3 weeks"
        else -> (days / 7.0).roundToInt().let { LocalResources.current.getQuantityString(R.plurals.airs_in_weeks, it, it) }
    }
}

/** An episode's air date in full: "Air date: Monday 14 December"; "Date not announced" without one */
@Composable
fun upcomingAirDateText(episode: BaseItem): String =
    episode.data.premiereDate?.let {
        stringResource(R.string.air_date_line, formatAirDate(it, "EEEEdMMMM"))
    } ?: stringResource(R.string.air_date_unknown)

@Composable
private fun formatAirDate(
    date: LocalDateTime,
    skeleton: String,
): String {
    val locale = LocalConfiguration.current.locales[0]
    return date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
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
    // How much wider the card is right now than where it is heading, in pixels: positive while
    // it shrinks
    onWidthExcess: (Float) -> Unit = {},
    // False shows the card as not focused even when it has focus, such as while the page still
    // moves focus to the right episode
    showFocus: Boolean = true,
    // Still to air: no picture, its air date instead, and when it airs under its name
    upcoming: Boolean = false,
) {
    val width = EpisodeCardWidth
    val imageHeight = 111.dp
    val largeWidth = EpisodeCardLargeWidth
    val largeImageHeight = EpisodeCardLargeImageHeight
    // How visible a dimmed card's picture and texts are
    val dimmedImageAlpha = 0.57f
    val dimmedTextAlpha = 0.77f
    // How much of its colour a dimmed card's picture keeps (0 = black and white)
    val dimmedSaturation = 0.45f
    val interactionSource = remember { MutableInteractionSource() }
    val hasFocus by interactionSource.collectIsFocusedAsState()
    val focused = hasFocus && showFocus
    val large = growOnFocus && (focused || current)
    val spec = tween<Dp>(durationMillis = 250, easing = FastOutSlowInEasing)
    val cardWidth by animateDpAsState(if (large) largeWidth else width, spec, label = "episodeWidth")
    val cardImageHeight by animateDpAsState(if (large) largeImageHeight else imageHeight, spec, label = "episodeHeight")
    // Beside the large card, the others are dimmed and without colour
    val dimmed = growOnFocus && !large
    val colour by animateFloatAsState(if (dimmed) 0f else 1f, tween(250), label = "episodeColour")
    val density = LocalDensity.current
    SideEffect { onWidthExcess(with(density) { (cardWidth - if (large) largeWidth else width).toPx() }) }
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
            val imageModifier =
                Modifier
                    .width(cardWidth)
                    .height(cardImageHeight)
                    .clip(shape)
                    .then(
                        if (focused) Modifier.border(2.dp, EpisodeFocusColor, shape) else Modifier,
                    ).then(if (growOnFocus) Modifier.withoutColour(1f - colour, dimmedImageAlpha, dimmedSaturation) else Modifier)
            if (episode == null || upcoming) {
                // Not loaded yet: a plain dark fade on the diagonal, no icon. Still to air: the
                // same, with how soon it airs in the middle ("Airs in 3 days")
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        imageModifier.drawBehind {
                            // At 45 degrees, from the top left corner to the bottom right one
                            val reach = (size.width + size.height) / 2
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color(0xFF222222), Color(0xFF111111)),
                                    start = Offset.Zero,
                                    end = Offset(reach, reach),
                                ),
                            )
                        },
                ) {
                    if (upcoming && episode != null) {
                        Text(
                            text = upcomingCountdownText(episode),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = Spacing.sm),
                        )
                    }
                }
            } else {
                ItemCardImage(
                    item = episode,
                    name = episode.name,
                    showOverlay = true,
                    favorite = false,
                    watched = episode.data.userData?.played ?: false,
                    unwatchedCount = -1,
                    watchedPercent = episode.data.userData?.playedPercentage,
                    numberOfVersions = -1,
                    contentScale = ContentScale.Crop,
                    fillWidth = with(density) { largeWidth.roundToPx() },
                    // The card grows when focused: keep the full picture, not one decoded small
                    fullSize = true,
                    modifier = imageModifier,
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.graphicsLayer { alpha = 1f - (1f - colour) * (1f - dimmedTextAlpha) },
            ) {
                // A still to air episode without a title yet: "Episode 7"
                val untitledUpcoming =
                    episode
                        ?.takeIf { upcoming && it.name.isNullOrBlank() }
                        ?.data
                        ?.indexNumber
                        ?.let { stringResource(R.string.episode_n, it) }
                Text(
                    text =
                        untitledUpcoming
                            ?: listOfNotNull(episode?.data?.indexNumber?.let { "$it." }, episode?.name)
                                .joinToString("  "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // The episode's length, then a dot and its rating
                val runtime = episode?.data?.runTimeTicks
                val rating = episode?.data?.communityRating
                // Always there, empty when there is nothing to show (such as a card whose episode
                // is not loaded yet), so every card has the same height and the pictures line up
                run {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (upcoming && episode != null) {
                            Text(
                                text = upcomingAirDateText(episode),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (runtime == null && rating == null) {
                            Text(text = " ", style = MaterialTheme.typography.bodySmall)
                        }
                        runtime?.let {
                            Text(
                                text = resources.formatDuration((it / 10_000).milliseconds.roundMinutes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        rating?.let {
                            if (runtime != null) {
                                Text(
                                    text = "  ·  ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "★",
                                style = MaterialTheme.typography.bodySmall,
                                color = RatingStarColor,
                            )
                            Text(
                                text = " " + String.format(java.util.Locale.getDefault(), "%.1f", it),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Takes the colour out of what it draws ([amount] 1 = fully dimmed) and fades it towards [dimAlpha].
 * Fully dimmed keeps [saturation] of the colour. Without colour needs Android 10; before that the
 * picture is only faded
 */
private fun Modifier.withoutColour(
    amount: Float,
    dimAlpha: Float,
    saturation: Float = 0f,
): Modifier =
    if (amount <= 0f) {
        this
    } else {
        graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
            alpha = 1f - amount * (1f - dimAlpha)
        }.drawWithContent {
            drawContent()
            // Keeps the picture's lightness, takes the colour from this grey
            drawRect(Color.Gray, alpha = amount * (1f - saturation), blendMode = BlendMode.Saturation)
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
    // Where the focused episode sits, from the row's left edge
    startPadding: Dp = HeaderUtils.startPadding,
    // Left from the first episode moves focus here, such as the season list
    leftOfFirst: FocusRequester? = null,
    // How far the row runs on past its left edge, to the screen's edge; its left fade then
    // starts there and ends just before the focused episode
    bleedStart: Dp = 0.dp,
    // Sits on the current episode's card, so the page can put focus right on it
    currentRequester: FocusRequester = remember { FocusRequester() },
    // Up from an episode moves focus here, such as the episodes tab
    up: FocusRequester? = null,
    // False hides the focused card's focus, such as while the page still moves focus to the
    // right episode
    showFocus: Boolean = true,
    // Episodes from this index on are still to air
    upcomingFrom: Int = Int.MAX_VALUE,
    // Right from the last episode, such as on to the next season; null leaves right as it is
    rightOfLast: (() -> Unit)? = null,
) {
    // Where the focused episode sits, from the row's (bled) left edge
    val focusedStart = startPadding + bleedStart
    // Tuning value, kept local so Live Edit picks it up: as tall as the large card with its
    // texts, so the row keeps its height while cards grow
    val growingRowHeight = 234.dp
    val density = LocalDensity.current
    // Room after the last episode, so it too can move to the left and the row visibly ends
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val endPadding = (screenWidth - startPadding - EpisodeCardLargeWidth).coerceAtLeast(Spacing.xl)
    val offset = if (leading != null) 1 else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex + offset).coerceAtLeast(0))
    // Moving right, the large card being left behind shrinks while the row scrolls, which pulls
    // the focused card to the left as well. The row works out the scroll again on every frame of
    // it, so each time it leaves out what the cards before the focused one have still to shrink:
    // the target then stays put and the two movements add up to one glide
    val widthExcess = remember(episodes) { mutableMapOf<Int, Float>() }
    val focusedIndex = remember { IntArray(1) { -1 } }
    // The current episode changed from outside the row (it became known, or the episodes were
    // loaded) rather than by moving focus: go straight to it, so its card is there to take focus
    LaunchedEffect(currentIndex, episodes.size) {
        if (currentIndex in episodes.indices && focusedIndex[0] != currentIndex) {
            listState.scrollToItem(currentIndex + offset)
        }
    }
    // The focused episode sits as far left as it can, level with the title
    val leftAligned =
        remember(focusedStart, density, growOnFocus) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float {
                    val focused = focusedIndex[0]
                    val shrink =
                        if (growOnFocus) {
                            widthExcess.entries.sumOf { (k, v) -> if (k < focused && v > 0f) v.toDouble() else 0.0 }.toFloat()
                        } else {
                            0f
                        }
                    return offset - shrink - with(density) { focusedStart.toPx() }
                }
            }
        }
    // Tuning values, kept local so Live Edit picks them up: the season list's fade turned on its
    // side, a short fade at the left edge and a long one towards the right
    val maskStartAlpha = 0f
    val maskStartFadeEnd = 0.07f
    val maskEndFadeStart = 0.75f
    val maskEndFadeEnd = 0.969f
    CompositionLocalProvider(LocalBringIntoViewSpec provides leftAligned) {
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.Bottom,
            contentPadding =
                PaddingValues(start = focusedStart, end = endPadding, top = if (growOnFocus) 0.dp else Spacing.sm, bottom = Spacing.sm),
            modifier =
                modifier
                    .bleedToScreenEnd()
                    .then(
                        if (bleedStart > 0.dp) {
                            Modifier.layout { measurable, constraints ->
                                val extra = bleedStart.roundToPx()
                                val width = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth
                                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                                layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-extra, 0) }
                            }
                        } else {
                            Modifier
                        },
                    ).then(if (growOnFocus) Modifier.height(growingRowHeight) else Modifier)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // Bled to the screen's edge: the left fade ends just before the focused episode
                        val startFadeEnd =
                            if (bleedStart > 0.dp) {
                                ((focusedStart - Spacing.sm).toPx() / size.width).coerceIn(0.01f, maskEndFadeStart - 0.01f)
                            } else {
                                maskStartFadeEnd
                            }
                        drawRect(
                            Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = maskStartAlpha),
                                startFadeEnd to Color.Black,
                                maskEndFadeStart to Color.Black,
                                maskEndFadeEnd to Color.Transparent,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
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
                    upcoming = index >= upcomingFrom,
                    growOnFocus = growOnFocus,
                    current = index == currentIndex,
                    showFocus = showFocus,
                    onClick = { episode?.let { onClick(index, it) } },
                    onLongClick = { episode?.let { onLongClick(index, it) } },
                    onFocusChanged = {
                        if (it.isFocused) {
                            // The large card left behind starts to shrink now, but only reports it
                            // after the next composition, while the row works out its scroll at once:
                            // count its shrink from the start, so the first frame doesn't scroll too
                            // far and then back
                            val previous = currentIndex
                            if (growOnFocus && previous != index && previous in episodes.indices) {
                                widthExcess[previous] =
                                    (widthExcess[previous] ?: 0f) +
                                    with(density) { (EpisodeCardLargeWidth - EpisodeCardWidth).toPx() }
                            }
                            focusedIndex[0] = index
                            onFocusEpisode(index)
                        }
                    },
                    onWidthExcess = { widthExcess[index] = it },
                    modifier =
                        (if (index == currentIndex.coerceAtLeast(0)) Modifier.focusRequester(currentRequester) else Modifier)
                            .then(
                                Modifier.focusProperties {
                                    if (index == 0 && leftOfFirst != null) left = leftOfFirst
                                    if (up != null) this.up = up
                                },
                            ).then(
                                if (index == episodes.lastIndex && rightOfLast != null) {
                                    Modifier.onPreviewKeyEvent {
                                        if (it.key == Key.DirectionRight) {
                                            if (it.type == KeyEventType.KeyDown) rightOfLast()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            ),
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
    // Lines stay short enough to read comfortably
    textMaxWidth: Dp = 584.dp,
    // Longer text is cut off with "…"
    maxLines: Int = Int.MAX_VALUE,
) {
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
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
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
                    text = it.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .66f),
                )
            }
        }
    }
}
