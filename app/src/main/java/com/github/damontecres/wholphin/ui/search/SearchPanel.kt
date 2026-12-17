package com.github.damontecres.wholphin.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.ui.components.ExpandableFaButton
import com.github.damontecres.wholphin.ui.components.KeyboardAlignment
import com.github.damontecres.wholphin.ui.components.SearchEditTextBox
import com.github.damontecres.wholphin.ui.components.VoiceSearchButton
import com.github.damontecres.wholphin.ui.nav.navItemColor
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus

/**
 * Search as a side panel over the current page, opened from Search in the top menu
 *
 * The panel on the left has the search box, the recent searches and a button to clear them. The
 * on-screen keyboard is placed on the left too, under the panel, so the results show live on the
 * right while typing. The panel opens with focus in the search box. The search box and the search
 * options (the sliders button) work as the search bar at the top did before
 *
 * Back closes the keyboard, then goes back to the search box (from the recent searches or the
 * results), then closes the panel
 *
 * @param onClose close the panel, without opening anything
 * @param onOpenResult a result is being opened: close the panel
 */
@Composable
fun SearchPanel(
    preferences: UserPreferences,
    onClose: () -> Unit,
    onOpenResult: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(key = "search_panel"),
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchPrefs =
        viewModel.userPreferencesService.flow
            .collectAsState(preferences)
            .value.appPreferences.interfacePreferences.searchPreferences
    val recentSearches = searchPrefs.recentSearchesList
    val state by viewModel.state.collectAsState()
    val seerrActive by viewModel.seerrActive.collectAsState()
    var showViewOptions by rememberSaveable { mutableStateOf(false) }
    var showFilterTypeDialog by rememberSaveable { mutableStateOf(false) }

    var query by rememberSaveable { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    var isTextFieldFocused by remember { mutableStateOf(false) }
    // Each new value searches straight away and moves focus into the results
    var searchNowSignal by remember { mutableIntStateOf(0) }
    val textFieldFocusRequester = remember { FocusRequester() }

    fun searchNow(searchQuery: String) {
        if (searchQuery.isBlank()) return
        isSearchActive = false
        keyboardController?.hide()
        viewModel.addRecentSearch(searchQuery)
        searchNowSignal++
    }

    // Opens with focus in the search box; OK opens the keyboard, as in the search bar before. The
    // box may not be laid out on the first frame, so keep trying for a few frames
    LaunchedEffect(Unit) {
        repeat(30) {
            if (isTextFieldFocused) return@LaunchedEffect
            textFieldFocusRequester.tryRequestFocus()
            withFrameNanos { }
        }
    }

    BackHandler {
        when {
            isTextFieldFocused && isSearchActive -> {
                isSearchActive = false
                keyboardController?.hide()
            }

            !isTextFieldFocused -> {
                textFieldFocusRequester.tryRequestFocus()
            }

            else -> {
                onClose()
            }
        }
    }

    Row(
        modifier =
            modifier
                .focusProperties {
                    // Focus stays in the panel and its results, it doesn't reach the page behind
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Left ||
                            requestedFocusDirection == FocusDirection.Right ||
                            requestedFocusDirection == FocusDirection.Up ||
                            requestedFocusDirection == FocusDirection.Down
                        ) {
                            cancelFocusChange()
                        }
                    }
                }.focusGroup(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier =
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(SearchPanelWidthFraction)
                    .background(SearchPanelColor)
                    .padding(start = Spacing.lg, end = Spacing.md, top = Spacing.xl)
                    .focusGroup()
                    .verticalScroll(rememberScrollState()),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (searchPrefs.showVoiceSearchButton) {
                    VoiceSearchButton(
                        onSpeechResult = { spokenText ->
                            query = spokenText
                            searchNow(spokenText)
                        },
                        voiceInputManager = viewModel.voiceInputManager,
                    )
                }
                SearchEditTextBox(
                    value = query,
                    onValueChange = {
                        isSearchActive = true
                        query = it
                    },
                    onSearchClick = { searchNow(query) },
                    readOnly = !isSearchActive,
                    placeholder = stringResource(R.string.search_panel_placeholder),
                    iconAtEnd = true,
                    keyboardAlignment = KeyboardAlignment.LEFT,
                    modifier =
                        Modifier
                            .weight(1f)
                            .focusRequester(textFieldFocusRequester)
                            .onFocusChanged {
                                isTextFieldFocused = it.isFocused
                                if (!it.isFocused) isSearchActive = false
                            }.onPreviewKeyEvent { event ->
                                // Until OK is pressed the text box is read only, so the d-pad
                                // moves focus instead of the cursor
                                val isActivationKey = event.key in listOf(Key.DirectionCenter, Key.Enter)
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
                )
                // "< Search" closes the panel, back to the top menu
                PanelTextButton(
                    text = stringResource(R.string.search),
                    showBackChevron = true,
                    onClick = onClose,
                )
            }
            recentSearches.forEach { recent ->
                PanelTextButton(
                    text = recent,
                    onClick = {
                        query = recent
                        searchNow(recent)
                    },
                )
            }
            if (recentSearches.isNotEmpty()) {
                ClearHistoryButton(
                    onClick = viewModel::clearRecentSearches,
                    modifier = Modifier.padding(top = Spacing.md),
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (query.isBlank()) SearchPanelPageDim else SearchPanelColor),
        ) {
            if (query.isNotBlank()) {
                SearchPage(
                    initialQuery = query,
                    userPreferences = preferences,
                    viewModel = viewModel,
                    externalQuery = query,
                    searchNowSignal = searchNowSignal,
                    onOpenResult = {
                        viewModel.addRecentSearch(query)
                        onOpenResult()
                    },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(top = Spacing.lg),
                )
            }
        }
    }

    if (showViewOptions) {
        SearchViewOptionsDialog(
            combinedResults = searchPrefs.combinedSearchResults,
            onCombinedResultsChange = viewModel::setCombinedResults,
            voiceSearchButtonVisible = searchPrefs.showVoiceSearchButton,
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
}

/**
 * Text only, like the top menu: focus shows as the theme's focus colour
 */
@Composable
private fun PanelTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showBackChevron: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val color = navItemColor(selected = true, focused = focused, drawerOpen = true)
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                pressedContainerColor = Color.Transparent,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.padding(vertical = Spacing.sm),
        ) {
            if (showBackChevron) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = color,
                    modifier =
                        Modifier
                            .size(16.dp)
                            .rotate(180f),
                )
            }
            Text(
                text = text,
                color = color,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ClearHistoryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = .12f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                focusedContentColor = MaterialTheme.colorScheme.surface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.clear_search_history),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
        )
    }
}

// How much of the screen's width the panel takes (from the mockup)
private const val SearchPanelWidthFraction = .44f

// The panel's background, near black (from the mockup)
private val SearchPanelColor = Color(0xFF12110F)

// Over the page beside the panel, until there are results
private val SearchPanelPageDim = Color.Black.copy(alpha = .5f)
