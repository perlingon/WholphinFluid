package com.github.damontecres.wholphin.ui.detail.discover

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.ui.FontAwesome
import com.github.damontecres.wholphin.ui.RequestOrRestoreFocus
import com.github.damontecres.wholphin.ui.cards.DiscoverItemCard
import com.github.damontecres.wholphin.ui.cards.DiscoverPersonRow
import com.github.damontecres.wholphin.ui.cards.ItemCardImage
import com.github.damontecres.wholphin.ui.cards.ItemCardImageType
import com.github.damontecres.wholphin.ui.cards.ItemRow
import com.github.damontecres.wholphin.ui.cards.rememberShowTvLabel
import com.github.damontecres.wholphin.ui.components.Button
import com.github.damontecres.wholphin.ui.components.DetailRowsGroup
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.bleedToScreenEdges
import com.github.damontecres.wholphin.ui.components.pageSidePadding
import com.github.damontecres.wholphin.ui.letNotEmpty
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.rememberInt
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.util.ExceptionHandler
import kotlinx.coroutines.launch

private const val HEADER_ROW = 0
private const val OVERVIEW_ROW = HEADER_ROW + 1

// The seasons (series) or the film series (movie), right under the text and buttons
private const val FIRST_ROW = OVERVIEW_ROW + 1
private const val CAST_ROW = FIRST_ROW + 1
private const val CREW_ROW = CAST_ROW + 1
private const val SIMILAR_ROW = CREW_ROW + 1
private const val RECOMMENDED_ROW = SIMILAR_ROW + 1

/**
 * The page layout shared by the Discover movie and series pages, laid out like the app's own
 * movie and series pages: a first screen with the title, details, plot and the main button over
 * the backdrop, then the row panel with the text and all the buttons, the cast, the people behind
 * the camera and the rows of other titles
 *
 * @param firstScreen the title, details and plot; call the given function when something in it gets focus
 * @param panelTop the text and buttons at the top of the row panel; it gets the modifier to use
 *     and the function to call when one of its buttons gets focus
 * @param firstRow a row right under the text and buttons, such as the seasons; it gets the
 *     modifier to use
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DiscoverDetailsLayout(
    firstScreen: @Composable ColumnScope.(onFocusChanged: (FocusState) -> Unit) -> Unit,
    primaryAction: DiscoverPrimaryAction,
    primaryOnClick: () -> Unit,
    panelTop: @Composable (modifier: Modifier, buttonOnFocusChanged: (FocusState) -> Unit) -> Unit,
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

    // As on the movie page: the first screen stays put while it has focus, and the text and
    // buttons on the row panel go to the top. Further down, the rows scroll the usual way
    val listState = rememberLazyListState()
    var firstScreenHasFocus by remember { mutableStateOf(false) }
    var panelTopHasFocus by remember { mutableStateOf(false) }
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val bringIntoViewSpec =
        remember(defaultBringIntoViewSpec) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float =
                    if (firstScreenHasFocus || panelTopHasFocus) {
                        0f
                    } else {
                        defaultBringIntoViewSpec.calculateScrollDistance(offset, size, containerSize)
                    }
            }
        }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    // Space between the sections after the cast and crew rows, as on the movie page
    val sectionSpacing = Spacing.xl

    fun scrollToFirstScreen() {
        scope.launch(ExceptionHandler()) { listState.animateScrollToItem(0) }
    }

    fun scrollToPanelTop() {
        scope.launch(ExceptionHandler()) { listState.animateScrollToItem(1) }
    }

    val firstScreenOnFocusChanged: (FocusState) -> Unit = {
        if (it.isFocused) {
            position = HEADER_ROW
            scrollToFirstScreen()
        }
    }

    RequestOrRestoreFocus(focusRequesters.getOrNull(position))

    Box(modifier = modifier) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                // The rows' dark background reaches the bottom of the screen
                contentPadding = PaddingValues(bottom = 0.dp),
                // Full width, so the row panel reaches the screen's edges
                modifier =
                    Modifier
                        .fillMaxSize()
                        .bleedToScreenEdges(),
            ) {
                item {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        // The first screen: title, details, plot and the main button
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = screenHeight)
                                    .onFocusChanged { firstScreenHasFocus = it.hasFocus },
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(0.dp),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .pageSidePadding(),
                            ) {
                                firstScreen(firstScreenOnFocusChanged)
                                Spacer(Modifier.height(Spacing.lg))
                                DiscoverPrimaryButton(
                                    action = primaryAction,
                                    onClick = {
                                        position = HEADER_ROW
                                        primaryOnClick.invoke()
                                    },
                                    onFocusChanged = firstScreenOnFocusChanged,
                                    modifier =
                                        Modifier
                                            .padding(start = HeaderUtils.startPadding)
                                            .focusRequester(focusRequesters[HEADER_ROW]),
                                )
                            }
                        }
                    }
                }
                // Everything below the first screen, together on the row panel
                item {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        DetailRowsGroup {
                            panelTop(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = HeaderUtils.startPadding, top = Spacing.lg, bottom = Spacing.lg)
                                    .onFocusChanged { panelTopHasFocus = it.hasFocus }
                                    .focusRequester(focusRequesters[OVERVIEW_ROW]),
                            ) {
                                if (it.isFocused) {
                                    position = OVERVIEW_ROW
                                    scrollToPanelTop()
                                }
                            }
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

/**
 * The first screen's main button (request, pending, go to…), with its label always showing, as
 * the play button on the movie page
 */
@Composable
fun DiscoverPrimaryButton(
    action: DiscoverPrimaryAction,
    onClick: () -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
) {
    OnBackdropHeader {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier,
        ) {
            Button(
                onClick = onClick,
                enabled = action.enabled,
                contentPadding =
                    PaddingValues(start = Spacing.xs, end = Spacing.md, top = Spacing.xs, bottom = Spacing.xs),
                modifier = Modifier.onFocusChanged(onFocusChanged),
            ) {
                Box(modifier = Modifier.size(32.dp)) {
                    Text(
                        text = stringResource(action.icon),
                        style = MaterialTheme.typography.titleSmall,
                        fontSize = 16.sp,
                        fontFamily = FontAwesome,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                Spacer(Modifier.size(Spacing.xs))
                Text(
                    text = stringResource(action.title),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}

/**
 * The poster with the tagline and the full plot beside it, and the buttons under the text, as the
 * consensus card on the movie page
 */
@Composable
fun DiscoverPosterCard(
    type: SeerrItemType,
    title: String?,
    posterUrl: String?,
    tagline: String?,
    plot: String?,
    buttons: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Same sizes as the movie page's consensus card
    val posterWidth = 160.dp
    val posterHeight = 240.dp
    val textMaxWidth = 584.dp
    val shape = RoundedCornerShape(8.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        modifier = modifier,
    ) {
        ItemCardImage(
            type = ItemCardImageType.from(type),
            imageUrl = posterUrl,
            name = title,
            showOverlay = false,
            favorite = false,
            watched = false,
            unwatchedCount = -1,
            watchedPercent = null,
            numberOfVersions = -1,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .size(posterWidth, posterHeight)
                    .clip(shape),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.widthIn(max = textMaxWidth),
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
            plot?.let {
                OnBackdropHeader {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            buttons()
        }
    }
}
