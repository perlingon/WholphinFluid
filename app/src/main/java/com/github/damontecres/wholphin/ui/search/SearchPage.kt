package com.github.damontecres.wholphin.ui.search

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.cards.DiscoverItemCard
import com.github.damontecres.wholphin.ui.cards.GenreCard
import com.github.damontecres.wholphin.ui.cards.GridCard
import com.github.damontecres.wholphin.ui.cards.ItemRow
import com.github.damontecres.wholphin.ui.cards.ItemRowTitle
import com.github.damontecres.wholphin.ui.cards.rememberShowTvLabel
import com.github.damontecres.wholphin.ui.components.CircularProgress
import com.github.damontecres.wholphin.ui.components.ExpandableFaButton
import com.github.damontecres.wholphin.ui.components.NavButton
import com.github.damontecres.wholphin.ui.components.SearchEditTextBox
import com.github.damontecres.wholphin.ui.components.TabDetails
import com.github.damontecres.wholphin.ui.components.TabRow
import com.github.damontecres.wholphin.ui.components.VoiceSearchButton
import com.github.damontecres.wholphin.ui.components.rememberContextMenu
import com.github.damontecres.wholphin.ui.data.RowColumn
import com.github.damontecres.wholphin.ui.detail.CardGrid
import com.github.damontecres.wholphin.ui.detail.CardGridItem
import com.github.damontecres.wholphin.ui.detail.GridItemDetails
import com.github.damontecres.wholphin.ui.detail.livetv.ProgramDialog
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.nav.rememberDrawerSubmenu
import com.github.damontecres.wholphin.ui.onMain
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.titleStringRes
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.util.WholphinDispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.model.api.BaseItemKind
import timber.log.Timber
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

internal const val SEARCH_ROW = 0
internal const val TAB_ROW = SEARCH_ROW + 1
internal const val SEERR_ROW = TAB_ROW + 1
internal const val COMBINED_ROW = SEERR_ROW
internal const val RESULTS_START = SEERR_ROW + 1

/**
 * The search page: a search box with the results below it
 *
 * In the search side panel (see [com.github.damontecres.wholphin.ui.nav.SearchPanel]) the panel
 * has the search box, so this shows only the results for [externalQuery]
 *
 * @param externalQuery the query typed in the side panel, or null for the page's own search box
 * @param searchNowSignal for the side panel: each new value searches straight away, without waiting
 * for typing to stop, and then moves focus into the results
 * @param onOpenResult called before a result is opened
 * @param onQueryChange for the side panel: a word was removed from the search in the heading
 */
@Composable
fun SearchPage(
    initialQuery: String,
    userPreferences: UserPreferences,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
    externalQuery: String? = null,
    searchNowSignal: Int = 0,
    onOpenResult: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    showCaret: Boolean = false,
) {
    val inPanel = externalQuery != null
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val state by viewModel.state.collectAsState()
    val programDialogState by viewModel.programDialogState.collectAsState()

    // Start with current preferences, but collect updates when view options change
    val prefs =
        viewModel.userPreferencesService.flow
            .collectAsState(userPreferences)
            .value.appPreferences.interfacePreferences.searchPreferences
    // The side panel always shows the results split by type, a row for each
    val combinedMode = if (inPanel) false else prefs.combinedSearchResults
    val voiceSearchButtonVisible = prefs.showVoiceSearchButton

//    val query = rememberTextFieldState()
    var query by rememberSaveable { mutableStateOf(externalQuery ?: initialQuery) }
    LaunchedEffect(externalQuery) {
        if (externalQuery != null) query = externalQuery
    }
    val focusRequesters =
        remember(state.includedSearchableTypes.size) { List(RESULTS_START + state.includedSearchableTypes.size) { FocusRequester() } }

    val seerrActive by viewModel.seerrActive.collectAsState()
    var selectedTab by rememberSaveable(seerrActive, state.discoverEnabled) { mutableIntStateOf(0) }
    var showViewOptions by rememberSaveable { mutableStateOf(false) }
    var showFilterTypeDialog by rememberSaveable { mutableStateOf(false) }
    var searchClicked by rememberSaveable(query) { mutableStateOf(false) }
    var immediateSearchQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var showProgramDialog by remember { mutableStateOf(false) }

    val position by viewModel.position.collectAsState()

    fun setPosition(pos: RowColumn) {
        Timber.v("pos=%s", pos)
        viewModel.position.value = pos
    }

    val contextMenu = rememberContextMenu(userPreferences, viewModel)

    LifecycleResumeEffect(Unit) {
        onPauseOrDispose {
            viewModel.voiceInputManager.stopListening()
        }
    }

    fun triggerImmediateSearch(searchQuery: String) {
        immediateSearchQuery = searchQuery
        searchClicked = true
        viewModel.search(searchQuery, combinedMode)
    }

    LaunchedEffect(query, combinedMode) {
        when {
            immediateSearchQuery == query -> {
                immediateSearchQuery = null
            }

            else -> {
                delay(750.milliseconds)
                viewModel.search(query, combinedMode)
            }
        }
    }
    LaunchedEffect(Unit) {
        // In the side panel, focus stays in the panel until the user moves into the results
        if (!inPanel) focusRequesters.getOrNull(position.row)?.tryRequestFocus()
    }
    LaunchedEffect(searchNowSignal) {
        if (searchNowSignal > 0) {
            // The panel may have changed the query at the same time (a recent search was chosen):
            // wait for the page to catch up with it, as searchClicked is reset by a new query
            repeat(2) { withFrameNanos { } }
            if (query.isNotBlank()) {
                setPosition(RowColumn(SEARCH_ROW, 0))
                triggerImmediateSearch(query)
            }
        }
    }
    val onClickItem = { _: Int, item: BaseItem ->
        Timber.v("Clicked %s, type=%s", item.id, item.type)
        if (item.type == BaseItemKind.TV_PROGRAM || item.type == BaseItemKind.PROGRAM || item.type == BaseItemKind.LIVE_TV_PROGRAM) {
            viewModel.fetchProgramForDialog(item.id)
            showProgramDialog = true
        } else {
            onOpenResult()
            viewModel.navigationManager.navigateTo(item.destination())
        }
    }
    val onLongClickItem = { rowIndex: Int, index: Int, item: BaseItem ->
        setPosition(RowColumn(rowIndex, index))
        contextMenu.showContextMenu(index, item)
    }
    val onPlayItem = { _: Int, item: BaseItem ->
        onOpenResult()
        viewModel.navigationManager.navigateTo(Destination.Playback(item))
    }

    val onClickDiscover = { _: Int, item: DiscoverItem ->
        val dest =
            if (item.jellyfinItemId != null && item.type.baseItemKind != null) {
                Destination.MediaItem(
                    itemId = item.jellyfinItemId,
                    type = item.type.baseItemKind,
                )
            } else {
                Destination.DiscoveredItem(item)
            }
        onOpenResult()
        viewModel.navigationManager.navigateTo(dest)
    }

    var showHeader by rememberSaveable { mutableStateOf(true) }
    val positionCallback = { columns: Int, index: Int ->
        showHeader = index < columns
    }
    val showTabs =
        seerrActive && state.discoverEnabled && query.isNotBlank() && showHeader && combinedMode
    val isLibraryTab = selectedTab == 0

    // Results are only shown once a whole search is done: until then the previous search's
    // results stay, or a single "Searching…" if there are none, so the layout doesn't jump about as
    // each type's results come in
    val discoverIncluded = seerrActive && state.discoverEnabled
    val searchDone =
        state.includedSearchableTypes.none {
            state.results.getOrDefault(it, SearchResult.Searching) is SearchResult.Searching
        } &&
            !(discoverIncluded && state.seerrResults is SearchResult.Searching)
    var shownResults by remember { mutableStateOf<ShownSearchResults?>(null) }
    if (searchDone) {
        // The results map is updated in place as each type finishes, so keep a copy
        val done = ShownSearchResults(state.results.toMap(), state.seerrResults)
        if (done != shownResults) SideEffect { shownResults = done }
    }
    var shownCombined by remember { mutableStateOf<SearchResult?>(null) }
    if (state.combinedResults !is SearchResult.Searching && state.combinedResults != shownCombined) {
        SideEffect { shownCombined = state.combinedResults }
    }
    val shownCombinedResults =
        state.combinedResults.takeIf { it !is SearchResult.Searching } ?: shownCombined ?: SearchResult.Searching
    val shownSeerrResults =
        state.seerrResults.takeIf { it !is SearchResult.Searching } ?: shownResults?.seerr ?: SearchResult.Searching

    LaunchedEffect(seerrActive, query) {
        if (!seerrActive || query.isBlank()) {
            selectedTab = 0
        }
    }

    LaunchedEffect(
        searchClicked,
        state,
        combinedMode,
        selectedTab,
        seerrActive,
    ) {
        if (!searchClicked || position.row > TAB_ROW) return@LaunchedEffect

        withContext(WholphinDispatchers.IO) {
            // Want to focus on the first successful row after all the ones before it are finished searching
            val results =
                if (isLibraryTab) {
                    if (combinedMode) {
                        listOf(state.combinedResults)
                    } else {
                        state.includedSearchableTypes.map { state.results[it] }
                    }
                } else {
                    listOf(state.seerrResults)
                }
            val firstSuccess =
                results.indexOfFirst { it is SearchResult.Success || it is SearchResult.SuccessSeerr }
            if (firstSuccess >= 0) {
                val anyBeforeSearching =
                    results.subList(0, firstSuccess).any { it is SearchResult.Searching }
                if (!anyBeforeSearching) {
                    val targetRow =
                        if (isLibraryTab) {
                            if (combinedMode) {
                                COMBINED_ROW
                            } else {
                                firstSuccess
                            }
                        } else {
                            SEERR_ROW
                        }
//                    setPosition(RowColumn(targetRow, 0))
                    onMain { focusRequesters.getOrNull(targetRow)?.tryRequestFocus() }
                }
            }
        }
    }

    val tabs =
        remember(seerrActive, state.discoverEnabled) {
            buildList {
                add(TabDetails(R.string.library))
                if (seerrActive && state.discoverEnabled) {
                    add(TabDetails(R.string.discover))
                }
            }
        }

    // Beside the nav drawer, the tabs are a submenu in the drawer instead of a row on the page
    val tabsInDrawer =
        rememberDrawerSubmenu(
            tabs = tabs,
            selectedIndex = selectedTab,
            onSelect = {
                selectedTab = it
                val row =
                    when (it) {
                        0 -> COMBINED_ROW
                        else -> SEERR_ROW
                    }
                setPosition(RowColumn(row, 0))
            },
            enabled = seerrActive && state.discoverEnabled && query.isNotBlank() && combinedMode,
        )

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (!inPanel) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                var isSearchActive by remember { mutableStateOf(false) }
                var isTextFieldFocused by remember { mutableStateOf(false) }
                val textFieldFocusRequester = remember { FocusRequester() }

                BackHandler(isTextFieldFocused) {
                    when {
                        isSearchActive -> {
                            isSearchActive = false
                            keyboardController?.hide()
                        }

                        else -> {
                            focusManager.moveFocus(FocusDirection.Next)
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .padding(start = Spacing.md, end = Spacing.md, top = Spacing.md)
                            .focusGroup()
                            .focusRestorer(textFieldFocusRequester)
                            .focusRequester(focusRequesters[SEARCH_ROW]),
                ) {
                    AnimatedVisibility(
                        visible = voiceSearchButtonVisible,
                        enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                        exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
                    ) {
                        VoiceSearchButton(
                            onSpeechResult = { spokenText ->
                                query = spokenText
                                triggerImmediateSearch(spokenText)
                            },
                            voiceInputManager = viewModel.voiceInputManager,
                            modifier = Modifier.padding(end = Spacing.md),
                        )
                    }

                    SearchEditTextBox(
                        value = query,
                        onValueChange = {
                            isSearchActive = true
                            query = it
                        },
                        onSearchClick = { triggerImmediateSearch(query) },
                        readOnly = !isSearchActive,
                        modifier =
                            Modifier
                                .focusRequester(textFieldFocusRequester)
                                .onFocusChanged { state ->
                                    isTextFieldFocused = state.isFocused
                                    if (!state.isFocused) isSearchActive = false
                                }.onPreviewKeyEvent { event ->
                                    val isActivationKey =
                                        event.key in listOf(Key.DirectionCenter, Key.Enter)
                                    if (event.type == KeyEventType.KeyUp && isActivationKey && !isSearchActive) {
                                        isSearchActive = true
                                        keyboardController?.show()
                                        true
                                    } else {
                                        false
                                    }
                                },
                    )

                    ExpandableFaButton(
                        title = R.string.view_options,
                        iconStringRes = R.string.fa_sliders,
                        onClick = { showViewOptions = true },
                        modifier = Modifier.padding(start = Spacing.md),
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = showTabs && !tabsInDrawer,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                tabs = tabs,
                onClick = {
                    selectedTab = it
                    val row =
                        when (selectedTab) {
                            0 -> COMBINED_ROW
                            else -> SEERR_ROW
                        }
                    setPosition(RowColumn(row, 0))
                },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.md, end = Spacing.md)
                        .onFocusChanged {
                            if (it.hasFocus) setPosition(RowColumn(TAB_ROW, 0))
                        },
            )
        }
        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
//            SideEffect {
//                Timber.v("isLibraryTab=%s, combinedMode=%s", isLibraryTab, combinedMode)
//            }
            when {
                isLibraryTab && combinedMode -> {
                    SearchCombinedResults(
                        result = shownCombinedResults,
                        collectionImageUrl = viewModel::collectionImageUrl,
                        query = query.takeIf { inPanel }?.trim(),
                        focusRequester = focusRequesters[COMBINED_ROW],
                        onClickItem = onClickItem,
                        onLongClickItem = { index, item ->
                            onLongClickItem(COMBINED_ROW, index, item)
                        },
                        onPlayItem = onPlayItem,
                        onClickPosition = { setPosition(it) },
                        onClickDiscover = onClickDiscover,
                        positionCallback = positionCallback,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                !isLibraryTab && combinedMode -> {
                    SearchCombinedResults(
                        result = shownSeerrResults,
                        focusRequester = focusRequesters[SEERR_ROW],
                        onClickItem = onClickItem,
                        onLongClickItem = { _, _ -> },
                        onPlayItem = onPlayItem,
                        onClickPosition = { setPosition(it) },
                        onClickDiscover = onClickDiscover,
                        positionCallback = positionCallback,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Until a first search is done, one "Searching…" instead of a row for each type
                isLibraryTab && !searchDone && shownResults == null -> {
                    SearchingMessage(Modifier.fillMaxSize())
                }

                isLibraryTab -> {
                    // The heading with the search's words stays at the top; the rows scroll under
                    // it, cut off a little below it
                    Column {
                        if (inPanel) {
                            Box(modifier = Modifier.padding(start = FluidLayout.headlineInset(), end = Spacing.md, top = Spacing.sm)) {
                                val labelWords by viewModel.labelWords.collectAsState()
                                val people by viewModel.searchPeople.collectAsState()
                                val phrases by viewModel.searchPhrases.collectAsState()
                                val required by viewModel.requiredWords.collectAsState()
                                val optional by viewModel.optionalWords.collectAsState()
                                var newSearchWidth by remember { mutableIntStateOf(0) }
                                val hiddenEnd = LocalResultsHiddenEnd.current
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SearchWordsHeading(
                                        query = query,
                                        people = people,
                                        phrases = phrases,
                                        labelWords = labelWords,
                                        required = required,
                                        optional = optional,
                                        onQueryChange = onQueryChange,
                                        onToggleRequired = viewModel::toggleRequired,
                                        onDropOperators = { newQuery, newRequired ->
                                            viewModel.setRequired(newRequired)
                                            onQueryChange(newQuery)
                                        },
                                        modifier = Modifier.weight(1f),
                                        showCaret = showCaret,
                                    )
                                    // A new search is running; the results below are still the last one's
                                    if (!searchDone) {
                                        // Moved in from the right while the search panel is out
                                        // and the results' right end is off screen
                                        CircularProgress(
                                            Modifier
                                                .graphicsLayer {
                                                    translationX = -(hiddenEnd() - newSearchWidth - Spacing.md.toPx()).coerceAtLeast(0f)
                                                }.padding(end = Spacing.md, bottom = Spacing.md)
                                                .size(SearchSpinnerSize),
                                        )
                                    }
                                    // At the far right: clears the search to start a new one, so a
                                    // long search needn't be taken apart word by word
                                    NavButton(
                                        text = stringResource(R.string.search_new),
                                        selected = false,
                                        onClick = { onQueryChange("") },
                                        icon = Icons.Default.Close,
                                        transparent = true,
                                        // Level with the words (the heading has this much below them)
                                        modifier =
                                            Modifier
                                                .onSizeChanged { newSearchWidth = it.width }
                                                .padding(end = Spacing.md, bottom = Spacing.md),
                                    )
                                }
                            }
                        }
                        LazyColumn(
                            contentPadding =
                                PaddingValues(
                                    // In the search panel the rows reach the screen's edges; their
                                    // first cards start at the headline inset
                                    start = if (inPanel) 0.dp else Spacing.md,
                                    end = if (inPanel) 0.dp else Spacing.md,
                                    top = if (inPanel) Spacing.xs else Spacing.sm,
                                    bottom = Spacing.xxl,
                                ),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier.focusGroup(),
                        ) {
                            if (inPanel) {
                                item {
                                    val required by viewModel.requiredWords.collectAsState()
                                    val shown = if (searchDone) state.results else shownResults?.results
                                    val types = state.includedSearchableTypes
                                    val results = types.map { shown?.get(it) }
                                    val done = results.all { it is SearchResult.Success || it is SearchResult.SuccessSeerr }

                                    fun empty(type: BaseItemKind) = (shown?.get(type) as? SearchResult.Success)?.items.isNullOrEmpty()
                                    val noMoviesOrShows =
                                        done && types.filter { it == BaseItemKind.MOVIE || it == BaseItemKind.SERIES }.all { empty(it) }
                                    val nothing = done && types.all { empty(it) }
                                    // With "och" or "eller" every word is needed, as if all were required
                                    val people by viewModel.searchPeople.collectAsState()
                                    val phrases by viewModel.searchPhrases.collectAsState()
                                    val parsed = remember(query, people, phrases) { searchQuery(query, people.keys, phrases) }
                                    val anyNeeded = required.isNotEmpty() || parsed.hasOperators
                                    when {
                                        // A new search after one that found nothing: placeholder rows
                                        // instead of the old "nothing found" until it is done
                                        !searchDone && (noMoviesOrShows || nothing) -> {
                                            SearchingMessage(Modifier.fillMaxWidth())
                                        }

                                        anyNeeded && noMoviesOrShows -> {
                                            SearchNoMatches(
                                                message = stringResource(R.string.search_no_required_matches),
                                                onMakeAllOptional = {
                                                    viewModel.makeAllOptional()
                                                    // Without "och" and "eller", every word is optional
                                                    if (parsed.hasOperators) onQueryChange(parsed.withoutOperators())
                                                },
                                                onClear = { onQueryChange("") },
                                            )
                                        }

                                        !anyNeeded && nothing -> {
                                            SearchNoMatches(
                                                message = stringResource(R.string.search_no_word_matches),
                                                onMakeAllOptional = null,
                                                onClear = { onQueryChange("") },
                                            )
                                        }
                                    }
                                }
                            }
                            itemsIndexed(state.includedSearchableTypes) { index, type ->
                                val rowIndex = RESULTS_START + index
                                val shown = if (searchDone) state.results else shownResults?.results
                                val result = shown?.get(type) ?: SearchResult.NoQuery
                                val focusRequester =
                                    remember(state.includedSearchableTypes.size) {
                                        focusRequesters.getOrNull(rowIndex) ?: FocusRequester()
                                    }
                                SearchRowResult(
                                    title = type.titleStringRes,
                                    // In the side panel each row says how many it found: "4 filmer"
                                    titleText =
                                        (result as? SearchResult.Success)
                                            ?.takeIf { inPanel }
                                            ?.let { rowCountTitle(type, it.items.size) },
                                    result = result,
                                    rowIndex = rowIndex,
                                    position = position,
                                    focusRequester = focusRequester,
                                    onClickItem = onClickItem,
                                    onLongClickItem = { index, item ->
                                        onLongClickItem(rowIndex, index, item)
                                    },
                                    onClickPosition = { setPosition(it) },
                                    // The last search's results, faded while the new one runs
                                    modifier = Modifier.fillMaxWidth().alpha(if (searchDone) 1f else StaleResultsAlpha),
                                    cardContent = { index, item, mod, onClick, onLongClick ->
                                        if (type == BaseItemKind.BOX_SET && item != null) {
                                            // Collections get the same 16:9 card as everywhere else
                                            // collections are shown: their backdrop with the name on it
                                            CollectionResultCard(
                                                item = item,
                                                imageUrl = viewModel::collectionImageUrl,
                                                onClick = {
                                                    setPosition(RowColumn(rowIndex, index))
                                                    onClick.invoke()
                                                },
                                                onLongClick = onLongClick,
                                                modifier = mod,
                                            )
                                        } else {
                                            val itemPeople by viewModel.itemPeople.collectAsState()
                                            SearchPageCard(
                                                item = item,
                                                type = type,
                                                people = item?.let { itemPeople[it.id] }.orEmpty(),
                                                onClick = {
                                                    setPosition(RowColumn(rowIndex, index))
                                                    onClick.invoke()
                                                },
                                                onLongClick = onLongClick,
                                                modifier = mod,
                                            )
                                        }
                                    },
                                )
                            }

                            if (seerrActive && state.discoverEnabled) {
                                item {
                                    SearchRowResult(
                                        title = R.string.discover,
                                        result = if (searchDone) state.seerrResults else shownResults?.seerr ?: SearchResult.NoQuery,
                                        rowIndex = SEERR_ROW,
                                        position = position,
                                        focusRequester = focusRequesters[SEERR_ROW],
                                        onClickItem = onClickItem,
                                        onLongClickItem = { _, _ -> },
                                        onClickDiscover = onClickDiscover,
                                        onClickPosition = { setPosition(it) },
                                        cardContent = { _, _, _, _, _ -> },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        contextMenu.Compose()
    }

    if (showViewOptions) {
        SearchViewOptionsDialog(
            combinedResults = combinedMode,
            onCombinedResultsChange = viewModel::setCombinedResults,
            voiceSearchButtonVisible = voiceSearchButtonVisible,
            onVoiceSearchButtonVisibleChange = viewModel::setVoiceSearchButtonVisible,
            onClickFilterTypes = { showFilterTypeDialog = true },
            onDismissRequest = { showViewOptions = false },
        )
    }

    if (showFilterTypeDialog) {
        SearchTypeOptionsDialog(
            onDismissRequest = { showFilterTypeDialog = false },
            searchableTypes = state.possibleSearchableTypes,
            excludedSearchableTypes = state.excludedSearchableTypes,
            discoverAvailable = seerrActive,
            discoverEnabled = state.discoverEnabled,
            onClick = viewModel::onClickExcludeSearchableType,
            onClickDiscover = viewModel::onClickExcludeDiscover,
        )
    }

    if (showProgramDialog) {
        val context = LocalContext.current
        val onDismissRequest = { showProgramDialog = false }
        ProgramDialog(
            state = programDialogState.loading,
            canRecord = true,
            onDismissRequest = onDismissRequest,
            onWatch = {
                onDismissRequest.invoke()
                val channelId = it.data.channelId
                if (channelId != null) {
                    viewModel.navigationManager.navigateTo(
                        Destination.Playback(
                            itemId = channelId,
                            positionMs = 0L,
                        ),
                    )
                } else {
                    Toast.makeText(context, "Program has no channel ID", Toast.LENGTH_LONG).show()
                }
            },
            onRecord = { program, series ->
                viewModel.record(
                    programId = program.id,
                    series = series,
                )
                onDismissRequest.invoke()
            },
            onCancelRecord = { program, series ->
                viewModel.cancelRecording(
                    series = series,
                    timerId = if (series) program.data.seriesTimerId else program.data.timerId,
                )
                onDismissRequest.invoke()
            },
        )
    }
}

@Composable
fun SearchCombinedResults(
    result: SearchResult,
    focusRequester: FocusRequester,
    onClickItem: (Int, BaseItem) -> Unit,
    onLongClickItem: (Int, BaseItem) -> Unit,
    onPlayItem: (Int, BaseItem) -> Unit,
    onClickPosition: (RowColumn) -> Unit,
    onClickDiscover: (Int, DiscoverItem) -> Unit,
    positionCallback: (columns: Int, position: Int) -> Unit,
    modifier: Modifier = Modifier,
    collectionImageUrl: (suspend (UUID, Int) -> String?)? = null,
    query: String? = null,
) {
    when (result) {
        SearchResult.NoQuery -> {}

        SearchResult.Searching -> {
            SearchingMessage(modifier)
        }

        is SearchResult.Error -> {
            SearchResultPlaceholder(
                title = stringResource(R.string.results),
                message = result.ex.localizedMessage ?: "Error occurred during search",
                messageColor = MaterialTheme.colorScheme.error,
                modifier = modifier.padding(Spacing.md),
            )
        }

        is SearchResult.Success -> {
            if (result.items.isEmpty()) {
                SearchResultPlaceholder(
                    title = stringResource(R.string.results),
                    message = stringResource(R.string.no_results),
                    modifier = modifier.padding(Spacing.md),
                )
            } else {
                SearchGrid(
                    items = result.items,
                    // In the search panel: a big heading with the query and the number of results
                    // (the size of a library's genre page title) instead of "Results"
                    title =
                        query?.let {
                            pluralStringResource(R.plurals.search_results_heading, result.items.size, it, result.items.size)
                        },
                    focusRequester = focusRequester,
                    onClickItem = onClickItem,
                    onLongClickItem = onLongClickItem,
                    onPlayItem = onPlayItem,
                    onClickPosition = onClickPosition,
                    positionCallback = positionCallback,
                    cardContent = { details ->
                        val item = details.item
                        if (item?.type == BaseItemKind.BOX_SET && collectionImageUrl != null) {
                            // Collections get the same card as everywhere else collections are
                            // shown: their backdrop with the name on it
                            val imageUrl by produceState<String?>(null, item.id, details.widthPx) {
                                value = collectionImageUrl(item.id, details.widthPx)
                            }
                            GenreCard(
                                genreId = item.id,
                                name = item.name,
                                imageUrl = imageUrl,
                                onClick = details.onClick,
                                onLongClick = details.onLongClick,
                                aspectRatio = AspectRatios.WIDE,
                                modifier = details.mod,
                            )
                        } else {
                            GridCard(
                                item = item,
                                onClick = details.onClick,
                                onLongClick = details.onLongClick,
                                modifier = details.mod,
                                fillWidth = details.widthPx,
                            )
                        }
                    },
                    modifier = modifier,
                )
            }
        }

        is SearchResult.SuccessSeerr -> {
            if (result.items.isEmpty()) {
                SearchResultPlaceholder(
                    title = stringResource(R.string.results),
                    message = stringResource(R.string.no_results),
                    modifier = modifier.padding(Spacing.md),
                )
            } else {
                val showTvLabel = rememberShowTvLabel(result.items)
                SearchGrid(
                    items = result.items,
                    focusRequester = focusRequester,
                    onClickItem = onClickDiscover,
                    onLongClickItem = { _, _ -> },
                    onPlayItem = { _, _ -> },
                    onClickPosition = onClickPosition,
                    positionCallback = positionCallback,
                    cardContent = { details ->
                        DiscoverItemCard(
                            item = details.item,
                            onClick = details.onClick,
                            onLongClick = details.onLongClick,
                            showTvLabel = showTvLabel,
                            modifier = details.mod,
                            // Fill the grid column
                            width = Dp.Unspecified,
                        )
                    },
                    modifier = modifier,
                )
            }
        }
    }
}

@Composable
private fun <T : CardGridItem> SearchGrid(
    items: List<T?>,
    title: String? = null,
    focusRequester: FocusRequester,
    onClickItem: (Int, T) -> Unit,
    onLongClickItem: (Int, T) -> Unit,
    onPlayItem: (Int, T) -> Unit,
    onClickPosition: (RowColumn) -> Unit,
    cardContent: @Composable (GridItemDetails<T>) -> Unit,
    positionCallback: (columns: Int, position: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = modifier,
    ) {
        if (title != null) {
            SearchResultsHeading(title)
        } else {
            ItemRowTitle(stringResource(R.string.results))
        }

        CardGrid(
            pager = items,
            onClickItem = { index, item ->
                onClickPosition.invoke(RowColumn(COMBINED_ROW, index))
                onClickItem.invoke(index, item)
            },
            onLongClickItem = onLongClickItem,
            onClickPlay = { index, item ->
                onClickPosition.invoke(RowColumn(COMBINED_ROW, index))
                onPlayItem.invoke(index, item)
            },
            letterPosition = { -1 },
            gridFocusRequester = focusRequester,
            showJumpButtons = false,
            showLetterButtons = false,
            positionCallback = positionCallback,
            modifier = Modifier.fillMaxSize(),
            cardContent = cardContent,
        )
    }
}

@Composable
fun SearchRowResult(
    @StringRes title: Int,
    result: SearchResult,
    rowIndex: Int,
    position: RowColumn,
    focusRequester: FocusRequester,
    onClickItem: (Int, BaseItem) -> Unit,
    onLongClickItem: (Int, BaseItem) -> Unit,
    onClickPosition: (RowColumn) -> Unit,
    modifier: Modifier = Modifier,
    titleText: String? = null,
    onClickDiscover: ((Int, DiscoverItem) -> Unit)? = null,
    cardContent: @Composable (
        index: Int,
        item: BaseItem?,
        modifier: Modifier,
        onClick: () -> Unit,
        onLongClick: () -> Unit,
    ) -> Unit,
) {
    when (val r = result) {
        is SearchResult.Error -> {
            SearchResultPlaceholder(
                title = stringResource(title),
                message = r.ex.localizedMessage ?: "Error occurred during search",
                messageColor = MaterialTheme.colorScheme.error,
                modifier = Modifier,
            )
        }

        SearchResult.NoQuery -> {
            // no-op
        }

        SearchResult.Searching -> {
            SearchResultPlaceholder(
                title = stringResource(title),
                message = stringResource(R.string.searching),
                modifier = modifier,
            )
        }

        is SearchResult.Success -> {
            if (r.items.isNotEmpty()) {
                ItemRow(
                    title = titleText ?: stringResource(title),
                    items = r.items,
                    onClickItem = onClickItem,
                    onLongClickItem = onLongClickItem,
                    modifier = modifier.focusRequester(focusRequester),
                    cardContent = cardContent,
                )
            }
        }

        is SearchResult.SuccessSeerr -> {
            if (r.items.isNotEmpty()) {
                val showTvLabel = rememberShowTvLabel(r.items)
                ItemRow(
                    title = stringResource(title),
                    items = r.items,
                    onClickItem = { index, item ->
                        onClickPosition.invoke(RowColumn(rowIndex, index))
                        onClickDiscover?.invoke(index, item)
                    },
                    onLongClickItem = { _, _ -> },
                    modifier = modifier.focusRequester(focusRequester),
                    cardContent = { index: Int, item: DiscoverItem?, mod: Modifier, onClick: () -> Unit, onLongClick: () -> Unit ->
                        DiscoverItemCard(
                            item = item,
                            onClick = onClick,
                            onLongClick = onLongClick,
                            showTvLabel = showTvLabel,
                            modifier = mod,
                        )
                    },
                )
            }
        }
    }
}

/**
 * A results row's title with how many it found ("4 filmer", "50+ filmer" when the row is full),
 * for the types a library search
 * shows; other types keep their plain title
 */
@Composable
private fun rowCountTitle(
    type: BaseItemKind,
    count: Int,
): String {
    val plural =
        when (type) {
            BaseItemKind.MOVIE -> R.plurals.search_row_movies
            BaseItemKind.SERIES -> R.plurals.search_row_shows
            BaseItemKind.EPISODE -> R.plurals.search_row_episodes
            BaseItemKind.BOX_SET -> R.plurals.search_row_collections
            BaseItemKind.PERSON -> R.plurals.search_row_people
            else -> null
        }
    // A full row may have more than it fetched: "50+ filmer"
    val shown = if (count >= SEARCH_LIMIT) "$count+" else count.toString()
    return if (plural != null) pluralStringResource(plural, count, shown) else stringResource(type.titleStringRes)
}

/**
 * While a first search runs: placeholder rows in the shape of the results (a row title and a row
 * of cards), gently pulsing
 */
@Composable
fun SearchingMessage(modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "search_placeholder")
    val alpha by pulse.animateFloat(
        initialValue = PlaceholderAlphaLow,
        targetValue = PlaceholderAlphaHigh,
        animationSpec = infiniteRepeatable(tween(PlaceholderPulseMillis), RepeatMode.Reverse),
        label = "search_placeholder_alpha",
    )
    val color = MaterialTheme.colorScheme.onBackground
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        modifier =
            modifier
                .padding(start = Spacing.md + FluidLayout.headlineInset(), top = Spacing.lg)
                .graphicsLayer { this.alpha = alpha },
    ) {
        repeat(PlaceholderRows) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Box(
                    Modifier
                        .size(width = PlaceholderTitleWidth, height = PlaceholderTitleHeight)
                        .background(color.copy(alpha = PlaceholderShade), RoundedCornerShape(Spacing.xs)),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    repeat(PlaceholderCards) {
                        Box(
                            Modifier
                                .size(width = Cards.height2x3 * AspectRatios.TALL, height = Cards.height2x3)
                                .background(color.copy(alpha = PlaceholderShade), RoundedCornerShape(Spacing.sm)),
                        )
                    }
                }
            }
        }
    }
}

// Placeholder rows while a first search runs: how many, their look and their pulse
private const val PlaceholderRows = 2
private const val PlaceholderCards = 8
private val PlaceholderTitleWidth = 120.dp
private val PlaceholderTitleHeight = 20.dp
private const val PlaceholderShade = .12f
private const val PlaceholderAlphaLow = .5f
private const val PlaceholderAlphaHigh = 1f
private const val PlaceholderPulseMillis = 700

/**
 * How much of the results' right end is off screen (px), while the search panel is out and the
 * results reach past the screen's edge (see SearchPanel)
 */
val LocalResultsHiddenEnd = compositionLocalOf<() -> Float> { { 0f } }

// The spinner by the heading while a new search runs, and how faded the last results are meanwhile
private val SearchSpinnerSize = 28.dp
private const val StaleResultsAlpha = .5f

@Composable
fun SearchResultPlaceholder(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    messageColor: Color = MaterialTheme.colorScheme.onBackground,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier.padding(bottom = Spacing.xl),
    ) {
        // Like a row's title, and the row's content, at the left margin
        ItemRowTitle(title)
        Text(
            text = message,
            style = MaterialTheme.typography.titleMedium,
            color = messageColor,
            modifier = Modifier.padding(start = FluidLayout.headlineInset()),
        )
    }
}

// The results of a finished search, kept on screen while the next one runs
private data class ShownSearchResults(
    val results: Map<BaseItemKind, SearchResult>,
    val seerr: SearchResult,
)

/**
 * The search panel's heading over the results, as big as a library's genre page title
 */
@Composable
private fun SearchResultsHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = Spacing.md, bottom = Spacing.md),
    )
}

/**
 * A collection in a row of results: the 16:9 card used everywhere collections are shown, as high
 * as the episode cards
 */
@Composable
private fun CollectionResultCard(
    item: BaseItem,
    imageUrl: suspend (UUID, Int) -> String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val height = Cards.heightEpisode
    val width = height * AspectRatios.WIDE
    val widthPx = with(LocalDensity.current) { width.roundToPx() }
    val url by produceState<String?>(null, item.id, widthPx) {
        value = imageUrl(item.id, widthPx)
    }
    GenreCard(
        genreId = item.id,
        name = item.name,
        imageUrl = url,
        onClick = onClick,
        onLongClick = onLongClick,
        aspectRatio = AspectRatios.WIDE,
        modifier =
            modifier
                .padding(horizontal = Spacing.sm)
                .width(width),
    )
}
