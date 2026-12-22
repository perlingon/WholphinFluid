package com.github.damontecres.wholphin.ui.detail.discover

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.ui.RequestOrRestoreFocus
import com.github.damontecres.wholphin.ui.cards.DiscoverItemCard
import com.github.damontecres.wholphin.ui.cards.DiscoverPersonRow
import com.github.damontecres.wholphin.ui.cards.ItemRow
import com.github.damontecres.wholphin.ui.cards.rememberShowTvLabel
import com.github.damontecres.wholphin.ui.components.DetailRowsGroup
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.KeepBackdropImageAway
import com.github.damontecres.wholphin.ui.components.bleedToScreenEdges
import com.github.damontecres.wholphin.ui.letNotEmpty
import com.github.damontecres.wholphin.ui.rememberInt
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.util.ExceptionHandler
import kotlinx.coroutines.launch

private const val FRONT_ROW = 0

// The seasons (series) or the film series (movie), right under the front page
private const val FIRST_ROW = FRONT_ROW + 1
private const val CAST_ROW = FIRST_ROW + 1
private const val CREW_ROW = CAST_ROW + 1
private const val SIMILAR_ROW = CREW_ROW + 1
private const val RECOMMENDED_ROW = SIMILAR_ROW + 1

/**
 * The page layout shared by the Discover movie and series pages: a front page with the title,
 * details, plot, buttons, backdrop thumbnails and the poster (see [DiscoverFrontPage]), then the
 * cast, the people behind the camera and the rows of other titles, all on the row panel, so the
 * sharp backdrop image stays out of the way and only its colours show
 *
 * @param front the front page; it gets the modifier to use, the modifier for its buttons (which
 *     get focus when the page opens) and the function to call when something in it gets focus
 * @param firstRow a row right under the front page, such as the seasons; it gets the modifier to use
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DiscoverDetailsLayout(
    front: @Composable (modifier: Modifier, buttonsModifier: Modifier, onFocusChanged: (FocusState) -> Unit) -> Unit,
    firstRow: (@Composable (modifier: Modifier) -> Unit)?,
    cast: List<DiscoverItem>,
    crew: List<DiscoverItem>,
    similar: List<DiscoverItem>,
    recommended: List<DiscoverItem>,
    onClickItem: (Int, DiscoverItem) -> Unit,
    onClickPerson: (DiscoverItem) -> Unit,
    onLongClickPerson: (Int, DiscoverItem) -> Unit,
    onLongClickSimilar: (Int, DiscoverItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var position by rememberInt(0)
    val focusRequesters = remember { List(RECOMMENDED_ROW + 1) { FocusRequester() } }

    // The front page stays put while it has focus; further down, the rows scroll the usual way
    val listState = rememberLazyListState()
    var frontHasFocus by remember { mutableStateOf(false) }
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val bringIntoViewSpec =
        remember(defaultBringIntoViewSpec) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float =
                    if (frontHasFocus) {
                        0f
                    } else {
                        defaultBringIntoViewSpec.calculateScrollDistance(offset, size, containerSize)
                    }
            }
        }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    // Tuning values, kept local so Live Edit picks them up
    // How much of the first row shows under the front page
    val firstRowPeek = 64.dp
    // Space between the sections after the cast and crew rows, as on the movie page
    val sectionSpacing = Spacing.xl

    fun scrollToTop() {
        scope.launch(ExceptionHandler()) { listState.animateScrollToItem(0) }
    }

    val frontOnFocusChanged: (FocusState) -> Unit = {
        if (it.isFocused) {
            position = FRONT_ROW
            scrollToTop()
        }
    }

    RequestOrRestoreFocus(focusRequesters.getOrNull(position))
    // Only the backdrop's colours show on these pages, also before anything has focus and while
    // going from one Discover page to the next
    KeepBackdropImageAway()

    Box(modifier = modifier) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            LazyColumn(
                state = listState,
                // The rows' dark background reaches the bottom of the screen
                contentPadding = PaddingValues(bottom = 0.dp),
                // Full width, so the row panel reaches the screen's edges
                modifier =
                    Modifier
                        .fillMaxSize()
                        .bleedToScreenEdges(),
            ) {
                // The whole page on the row panel
                item {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        DetailRowsGroup {
                            front(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = screenHeight - Spacing.lg - Spacing.md - firstRowPeek)
                                    .padding(start = HeaderUtils.startPadding, top = Spacing.xl, end = Spacing.xl)
                                    .onFocusChanged { frontHasFocus = it.hasFocus },
                                Modifier.focusRequester(focusRequesters[FRONT_ROW]),
                                frontOnFocusChanged,
                            )
                            firstRow?.invoke(
                                Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { if (it.hasFocus) position = FIRST_ROW }
                                    .focusRequester(focusRequesters[FIRST_ROW]),
                            )
                            cast.letNotEmpty { people ->
                                DiscoverPersonRow(
                                    people = people,
                                    title = R.string.cast_title,
                                    onClick = {
                                        position = CAST_ROW
                                        onClickPerson.invoke(it)
                                    },
                                    onLongClick = { index, person ->
                                        position = CAST_ROW
                                        onLongClickPerson.invoke(index, person)
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesters[CAST_ROW]),
                                )
                            }
                            crew.letNotEmpty { people ->
                                DiscoverPersonRow(
                                    people = people,
                                    title = R.string.behind_the_camera,
                                    onClick = {
                                        position = CREW_ROW
                                        onClickPerson.invoke(it)
                                    },
                                    onLongClick = { index, person ->
                                        position = CREW_ROW
                                        onLongClickPerson.invoke(index, person)
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesters[CREW_ROW]),
                                )
                            }
                            // The sections after the cast and crew, with more space between them
                            Column(
                                verticalArrangement = Arrangement.spacedBy(sectionSpacing),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = sectionSpacing - Spacing.md),
                            ) {
                                similar.letNotEmpty { items ->
                                    DiscoverItemRow(
                                        title = stringResource(R.string.more_like_this),
                                        items = items,
                                        onClickItem = { index, item ->
                                            position = SIMILAR_ROW
                                            onClickItem.invoke(index, item)
                                        },
                                        onLongClickItem = { index, item ->
                                            position = SIMILAR_ROW
                                            onLongClickSimilar.invoke(index, item)
                                        },
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequesters[SIMILAR_ROW]),
                                    )
                                }
                                recommended.letNotEmpty { items ->
                                    DiscoverItemRow(
                                        title = stringResource(R.string.recommended),
                                        items = items,
                                        onClickItem = { index, item ->
                                            position = RECOMMENDED_ROW
                                            onClickItem.invoke(index, item)
                                        },
                                        onLongClickItem = { index, item ->
                                            position = RECOMMENDED_ROW
                                            onLongClickSimilar.invoke(index, item)
                                        },
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequesters[RECOMMENDED_ROW]),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DiscoverItemRow(
    title: String,
    items: List<DiscoverItem>,
    onClickItem: (Int, DiscoverItem) -> Unit,
    onLongClickItem: (Int, DiscoverItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val showTvLabel = rememberShowTvLabel(items)
    ItemRow(
        title = title,
        items = items,
        onClickItem = onClickItem,
        onLongClickItem = onLongClickItem,
        cardContent = { _, item, mod, onClick, onLongClick ->
            DiscoverItemCard(
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                showTvLabel = showTvLabel,
                modifier = mod,
            )
        },
        modifier = modifier,
    )
}
