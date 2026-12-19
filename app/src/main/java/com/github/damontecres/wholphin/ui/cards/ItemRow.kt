package com.github.damontecres.wholphin.ui.cards

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.ui.nav.BackdropContrast
import com.github.damontecres.wholphin.ui.nav.BackdropDebug
import com.github.damontecres.wholphin.ui.rememberInt
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.rowHeadline
import com.github.damontecres.wholphin.ui.tryRequestFocus

@Composable
fun <T> ItemRow(
    title: String,
    items: List<T?>,
    onClickItem: (Int, T) -> Unit,
    onLongClickItem: (Int, T) -> Unit,
    cardContent: @Composable (
        index: Int,
        item: T?,
        modifier: Modifier,
        onClick: () -> Unit,
        onLongClick: () -> Unit,
    ) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = Spacing.card,
    showViewMore: Boolean = false,
    viewMoreCardContent: @Composable (Modifier) -> Unit = {},
    focusStart: Int = 0,
) {
    val state = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val focusRequester = remember { FocusRequester() }
    var position by rememberInt()
    // One card's width (plus the gap) stays free right of the focused card, and after the last
    // card, so the row never ends flush with the screen edge
    var cardWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val endGapPx = cardWidthPx + with(density) { horizontalPadding.toPx() }
    val defaultSpec = LocalBringIntoViewSpec.current
    val rowSpec =
        remember(defaultSpec, endGapPx) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float = defaultSpec.calculateScrollDistance(offset, size, (containerSize - endGapPx).coerceAtLeast(size))
            }
        }

    val currentOnClickItem by rememberUpdatedState(onClickItem)
    // Each new value of focusStart moves focus to the first card, scrolled back to the start
    LaunchedEffect(focusStart) {
        if (focusStart > 0) {
            position = 0
            state.scrollToItem(0)
            withFrameNanos { }
            firstFocus.tryRequestFocus()
        }
    }
    val currentOnLongClickItem by rememberUpdatedState(onLongClickItem)

    Column(
        // Headline to its cards
        verticalArrangement = Arrangement.spacedBy(Spacing.item),
        modifier =
            modifier
                // Development switch, see BackdropDebug
                .alpha(if (BackdropDebug.hideRows) 0f else 1f)
                .focusProperties {
                    onEnter = {
                        focusRequester.tryRequestFocus()
                    }
                },
    ) {
        // An empty title leaves the headline out, such as under a tab that already says it
        if (title.isNotEmpty()) ItemRowTitle(title)

        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
            LazyRow(
                state = state,
                horizontalArrangement = Arrangement.spacedBy(horizontalPadding),
                contentPadding =
                    PaddingValues(
                        // The first card lines up with the headlines; the rest scroll full width
                        start = FluidLayout.rowStart(horizontalPadding),
                        end = horizontalPadding + with(density) { cardWidthPx.toDp() } + horizontalPadding,
                        top = Spacing.sm,
                        bottom = Spacing.sm,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRestorer(firstFocus)
                        .focusRequester(focusRequester),
            ) {
                itemsIndexed(items) { index, item ->
                    // The last focused card is the one focus comes back to, also after it scrolled away
                    val cardModifier =
                        remember(index, position) {
                            if (index == position) {
                                Modifier.focusRequester(firstFocus)
                            } else {
                                Modifier
                            }.onFocusChanged { if (it.isFocused) position = index }
                                .onSizeChanged { if (index == 0) cardWidthPx = it.width }
                        }

                    val onClick =
                        remember(index, item) {
                            {
                                position = index
                                if (item != null) currentOnClickItem(index, item)
                            }
                        }

                    val onLongClick =
                        remember(index, item) {
                            {
                                position = index
                                if (item != null) currentOnLongClickItem(index, item)
                            }
                        }

                    cardContent.invoke(
                        index,
                        item,
                        cardModifier,
                        onClick,
                        onLongClick,
                    )
                }
                if (showViewMore) {
                    item {
                        val cardModifier =
                            remember(items.size, position) {
                                if (position == items.size) {
                                    Modifier.focusRequester(firstFocus)
                                } else {
                                    Modifier
                                }
                            }
                        viewMoreCardContent.invoke(cardModifier)
                    }
                }
            }
        }
    }
}

@Composable
@NonRestartableComposable
fun ItemRowTitle(
    title: String,
    modifier: Modifier = Modifier,
) = Text(
    text = title,
    style = MaterialTheme.typography.rowHeadline,
    color = BackdropContrast.rowText(),
    // Row titles line up with the page's title, at the left margin
    modifier = modifier.padding(start = FluidLayout.headlineInset()),
)
