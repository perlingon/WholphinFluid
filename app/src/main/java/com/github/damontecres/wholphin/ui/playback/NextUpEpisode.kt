package com.github.damontecres.wholphin.ui.playback

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.AppColors
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.PreviewTvSpec
import com.github.damontecres.wholphin.ui.cards.cardFocusBorder
import com.github.damontecres.wholphin.ui.components.Button
import com.github.damontecres.wholphin.ui.dot
import com.github.damontecres.wholphin.ui.formatDuration
import com.github.damontecres.wholphin.ui.formatTime
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.WholphinTheme
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.Clock
import com.github.damontecres.wholphin.ui.util.LocalClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

// The way in, after the video has started to shrink: the headline and picture come from the side,
// then the details and the buttons rise into place. Times in ms from when the video starts to move
private const val HEADLINE_DELAY = 250
private const val DETAILS_DELAY = 300
private const val BUTTONS_DELAY = 350
private const val ENTRANCE_DURATION = 250
private val HEADLINE_SHIFT = 24.dp
private val RISE = 12.dp

/** Fades in while moving the short way from [fromX]/[fromY] to its place */
@Composable
private fun Modifier.nextUpEntrance(
    delayMillis: Int,
    fromX: Dp = 0.dp,
    fromY: Dp = 0.dp,
): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(ENTRANCE_DURATION, delayMillis, LinearOutSlowInEasing))
    }
    return graphicsLayer {
        val left = 1f - progress.value
        alpha = progress.value
        // No offscreen layer, which would clip the focused card while it fades in
        compositingStrategy = CompositingStrategy.ModulateAlpha
        translationX = fromX.toPx() * left
        translationY = fromY.toPx() * left
    }
}

/**
 * The next up episode during playback: a column beside the shrunk video
 */
@Composable
fun NextUpEpisode(
    headline: String,
    title: String?,
    imageUrl: String?,
    onClick: () -> Unit,
    timeLeft: Duration?,
    countdownTotal: Duration,
    modifier: Modifier = Modifier,
    aspectRatio: Float = AspectRatios.WIDE,
    runtime: Duration? = null,
    isEpisode: Boolean = true,
    onOneMore: () -> Unit = {},
    onStop: () -> Unit = {},
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    // Back to the thumbnail when a cancelled countdown takes the buttons under it away
    LaunchedEffect(timeLeft == null) { focusRequester.tryRequestFocus() }
    Column(
        modifier = modifier,
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.nextUpEntrance(HEADLINE_DELAY, fromX = HEADLINE_SHIFT),
        )
        NextUpCard(
            imageUrl = imageUrl,
            onClick = onClick,
            timeLeft = timeLeft,
            countdownTotal = countdownTotal,
            interactionSource = interactionSource,
            modifier =
                Modifier
                    .nextUpEntrance(HEADLINE_DELAY, fromX = HEADLINE_SHIFT)
                    .padding(top = Spacing.lg)
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio.coerceAtLeast(AspectRatios.MIN))
                    .focusRequester(focusRequester),
        )
        Text(
            text = title ?: "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.nextUpEntrance(DETAILS_DELAY, fromY = RISE).padding(top = Spacing.lg),
        )
        runtime?.let {
            RuntimeAndEnd(it, Modifier.nextUpEntrance(DETAILS_DELAY, fromY = RISE).padding(top = Spacing.sm))
        }
        // Only while the next episode starts on its own
        if (timeLeft != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.nextUpEntrance(BUTTONS_DELAY, fromY = RISE).padding(top = Spacing.lg),
            ) {
                NextUpButton(R.string.stop, R.drawable.baseline_stop_24, onStop)
                if (isEpisode) {
                    NextUpButton(R.string.one_more_episode, R.drawable.baseline_skip_next_24, onOneMore)
                }
            }
        }
    }
}

@Composable
private fun NextUpButton(
    @StringRes text: Int,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        // Narrow sides so both fit side by side in the column
        contentPadding = PaddingValues(horizontal = Spacing.sm + Spacing.xs, vertical = Spacing.xs),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(text),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

@Composable
private fun RuntimeAndEnd(
    runtime: Duration,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val now by LocalClock.current.now
    val text =
        remember(now, runtime) {
            buildAnnotatedString {
                append(resources.formatDuration(runtime))
                dot()
                val endsAt = now.plus(runtime.toJavaDuration())
                val endTimeStr = formatTime(context, endsAt)
                append(resources.getString(R.string.ends_at, endTimeStr))
            }
        }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Takes the place of the next up column after a long time without a button press. Nothing plays
 * until one of the answers is picked.
 */
@Composable
fun BreakQuestion(
    title: String,
    imageUrl: String?,
    runtime: Duration?,
    isEpisode: Boolean,
    onContinue: () -> Unit,
    onOneMore: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbnailWidth = 96.dp // e.g. 80, 96, 112 dp
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.tryRequestFocus() }
    Column(
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.need_a_break),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.nextUpEntrance(HEADLINE_DELAY, fromX = HEADLINE_SHIFT),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .nextUpEntrance(DETAILS_DELAY, fromY = RISE)
                    .padding(top = Spacing.lg, bottom = Spacing.md),
        ) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .width(thumbnailWidth)
                        .aspectRatio(AspectRatios.WIDE)
                        .clip(RoundedCornerShape(8.dp)),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                runtime?.let { RuntimeAndEnd(it) }
            }
        }
        Column(modifier = Modifier.nextUpEntrance(BUTTONS_DELAY, fromY = RISE)) {
            BreakAnswer(
                text = R.string.continue_string,
                icon = R.drawable.baseline_play_arrow_24,
                onClick = onContinue,
                modifier = Modifier.focusRequester(focusRequester),
            )
            if (isEpisode) {
                BreakAnswer(
                    text = R.string.one_more_episode,
                    icon = R.drawable.baseline_skip_next_24,
                    onClick = onOneMore,
                )
            }
            BreakAnswer(
                text = R.string.stop,
                icon = R.drawable.baseline_stop_24,
                onClick = onStop,
            )
        }
    }
}

@Composable
private fun BreakAnswer(
    @StringRes text: Int,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
        modifier =
            modifier
                .padding(top = Spacing.sm)
                .fillMaxWidth(),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(text),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .padding(start = Spacing.sm)
                    .weight(1f),
        )
    }
}

/**
 * Heading above the next episode, about what is left, with the same counting as the episode row:
 * "Only 3 episodes left this season", "Last episode of the season", "Last episode of the series",
 * "Time for season 3". Otherwise, and while the series isn't loaded, "Next Up". All but the new
 * season one end in "...". The newest season of a running show may still grow, so nothing is
 * counted there.
 */
@Composable
fun nextUpHeadline(
    next: BaseItem,
    seriesEpisodes: List<BaseItem>,
    seriesEnded: Boolean?,
): String {
    val fewLeft = 3 // Say how many are left from this number down, counting the next one
    val index = seriesEpisodes.indexOfFirst { it.id == next.id }
    val season = next.data.parentIndexNumber
    // Season 0 holds the specials, which aren't counted
    if (index < 0 || season == null || season == 0) return stringResource(R.string.next_up) + "..."
    val previousSeason = seriesEpisodes.getOrNull(index - 1)?.data?.parentIndexNumber
    val left = seriesEpisodes.drop(index).count { it.data.parentIndexNumber == season }
    val isLatestSeason = seriesEpisodes.none { (it.data.parentIndexNumber ?: 0) > season }
    val ended = seriesEnded == true
    val mayGrow = !ended && isLatestSeason
    return when {
        ended && isLatestSeason && left == 1 -> {
            stringResource(R.string.last_episode_of_series) + "..."
        }

        previousSeason != null && previousSeason in 1..<season && next.data.indexNumber == 1 -> {
            stringResource(R.string.season_begins, season)
        }

        mayGrow -> {
            stringResource(R.string.next_up) + "..."
        }

        left == 1 -> {
            stringResource(R.string.last_episode_of_season) + "..."
        }

        left <= fewLeft -> {
            pluralStringResource(R.plurals.only_episodes_left, left, left) + "..."
        }

        else -> {
            stringResource(R.string.next_up) + "..."
        }
    }
}

@Composable
fun NextUpCard(
    imageUrl: String?,
    onClick: () -> Unit,
    timeLeft: Duration?,
    countdownTotal: Duration,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    Card(
        border = cardFocusBorder(),
        modifier = modifier,
        onClick = onClick,
        interactionSource = interactionSource,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )

            CountdownButton(
                timeLeft = timeLeft,
                total = countdownTotal,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/**
 * The seconds left (or a play icon) in a dark circle, with a ring that fills up during the
 * countdown. No ring when nothing counts down.
 */
@Composable
private fun CountdownButton(
    timeLeft: Duration?,
    total: Duration,
    modifier: Modifier = Modifier,
) {
    val diameter = 68.dp // Diameter, e.g. 60, 68, 80 dp
    val ringWidth = 5.dp // e.g. 3, 5, 7 dp
    val counting = timeLeft != null && timeLeft >= Duration.ZERO && total > Duration.ZERO
    val filled = remember { Animatable(0f) }
    LaunchedEffect(timeLeft) {
        if (counting) {
            // Heads for where the next tick will be, so the ring moves evenly and ends full
            val target = ((total - timeLeft!! + 1.seconds) / total).toFloat().coerceIn(0f, 1f)
            filled.animateTo(target, tween(durationMillis = 1000, easing = LinearEasing))
        }
    }
    val ringColor = MaterialTheme.colorScheme.border
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .25f)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(diameter)
                .background(AppColors.TransparentBlack50, shape = CircleShape)
                .drawBehind {
                    if (counting) {
                        val stroke = Stroke(width = ringWidth.toPx())
                        val inset = stroke.width / 2
                        val arcSize = Size(this.size.width - stroke.width, this.size.height - stroke.width)
                        drawCircle(trackColor, radius = arcSize.width / 2, style = stroke)
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * filled.value,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = stroke,
                        )
                    }
                },
    ) {
        if (timeLeft != null && timeLeft > Duration.ZERO) {
            Text(
                text = timeLeft.toString(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

@OptIn(ExperimentalCoilApi::class)
@PreviewTvSpec
@Composable
private fun NextUpEpisodePreview() {
    WholphinTheme(true) {
        val theme = MaterialTheme.colorScheme
        val previewHandler =
            AsyncImagePreviewHandler {
                ColorImage(theme.surfaceVariant.toArgb())
            }
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black),
        ) {
            CompositionLocalProvider(
                LocalAsyncImagePreviewHandler provides previewHandler,
                LocalClock provides Clock(),
            ) {
                NextUpEpisode(
                    headline = "Next Up...",
                    title = "Episode Title",
                    imageUrl = "",
                    onClick = {},
                    aspectRatio = AspectRatios.WIDE,
                    timeLeft = 12.seconds,
                    countdownTotal = 30.seconds,
                    runtime = 32.minutes + 20.seconds,
                    modifier =
                        Modifier
                            .padding(Spacing.xxl)
                            .width(264.dp)
                            .align(Alignment.TopEnd),
                )
            }
        }
    }
}
