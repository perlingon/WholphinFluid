package com.github.damontecres.wholphin.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.ui.components.BackdropGlows
import com.github.damontecres.wholphin.ui.components.SearchEditTextBox
import com.github.damontecres.wholphin.ui.components.VoiceSearchButton
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.theme.LocalHeadlineInset
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import kotlinx.coroutines.delay

// Suggestions are asked for once the keys pause this long
private const val SuggestionDelayMs = 150L

/**
 * Search as a side panel over the current page, opened from Search in the top menu
 *
 * The panel on the left has the search box, the recent searches and a button to clear them. The
 * on-screen keyboard is placed on the left too, under the panel, so the results show live on the
 * right while typing. The panel opens with focus in the search box, which works as the search bar
 * at the top did before. The search options are fixed: one combined list of results, the voice
 * button shown and every type searched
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
    val searchPrefs =
        viewModel.userPreferencesService.flow
            .collectAsState(preferences)
            .value.appPreferences.interfacePreferences.searchPreferences
    val recentSearches = searchPrefs.recentSearchesList
    val textFieldFocusRequester = remember { FocusRequester() }
    val recentFocusRequesters = remember(recentSearches.size) { List(recentSearches.size) { FocusRequester() } }
    // After removing a recent search, which one to focus once the list has updated
    var focusAfterRemove by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(recentSearches) {
        val index = focusAfterRemove ?: return@LaunchedEffect
        focusAfterRemove = null
        withFrameNanos { }
        recentFocusRequesters
            .getOrNull(index.coerceAtMost(recentFocusRequesters.size - 1))
            ?.tryRequestFocus()
            ?: textFieldFocusRequester.tryRequestFocus()
    }

    var query by rememberSaveable { mutableStateOf("") }
    var isTextFieldFocused by remember { mutableStateOf(false) }
    // The panel's own keyboard, at the bottom of the panel: shown and focused by OK on the search box
    var keyboardShown by rememberSaveable { mutableStateOf(false) }
    val keyboardFocusRequester = remember { FocusRequester() }
    // After a word suggestion is picked, the keyboard hides and two buttons take its place: show
    // the results (searches, saves the search and moves into the results) or keep typing
    var pickChoiceShown by rememberSaveable { mutableStateOf(false) }
    val pickChoiceFocusRequester = remember { FocusRequester() }
    LaunchedEffect(pickChoiceShown) {
        if (pickChoiceShown) {
            repeat(30) {
                if (pickChoiceFocusRequester.tryRequestFocus()) return@LaunchedEffect
                withFrameNanos { }
            }
        }
    }
    LaunchedEffect(keyboardShown) {
        if (keyboardShown) {
            // It may not be laid out on the first frame
            repeat(30) {
                if (keyboardFocusRequester.tryRequestFocus()) return@LaunchedEffect
                withFrameNanos { }
            }
        }
    }
    // Words offered above the keyboard for the word being typed
    val typing = currentWord(query)
    val suggestions by produceState(emptyList<String>(), typing, keyboardShown) {
        value =
            if (!keyboardShown || typing.isBlank()) {
                emptyList()
            } else {
                // Typing on: only ask once the keys pause a moment
                delay(SuggestionDelayMs)
                viewModel.suggestions(typing)
            }
    }
    // Each new value searches straight away and moves focus into the results
    var searchNowSignal by remember { mutableIntStateOf(0) }
    // The results are shown on the colour tint the screen had when the panel opened (the backdrop's
    // background glows), not on whatever the backdrop changes to while browsing the results
    val baseColor = MaterialTheme.colorScheme.background
    val tint = remember { Triple(BackdropGlows.primary, BackdropGlows.secondary, BackdropGlows.tertiary) }

    fun searchNow(searchQuery: String) {
        if (searchQuery.isBlank()) return
        keyboardShown = false
        pickChoiceShown = false
        viewModel.addRecentSearch(searchQuery)
        searchNowSignal++
    }

    // Opens with focus in the search box; OK opens the keyboard. The box may not be laid out on
    // the first frame, so keep trying for a few frames
    LaunchedEffect(Unit) {
        repeat(30) {
            if (isTextFieldFocused) return@LaunchedEffect
            textFieldFocusRequester.tryRequestFocus()
            withFrameNanos { }
        }
    }

    BackHandler {
        when {
            keyboardShown || pickChoiceShown -> {
                keyboardShown = false
                pickChoiceShown = false
                textFieldFocusRequester.tryRequestFocus()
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
                .drawBehind {
                    // Laid out over the whole screen, so the tint lines up with the backdrop's
                    if (query.isNotBlank()) drawTint(baseColor, tint.first, tint.second, tint.third)
                }.focusProperties {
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
                    .padding(start = Spacing.lg, end = Spacing.md, top = Spacing.xl, bottom = Spacing.lg)
                    .focusGroup(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .focusGroup()
                        .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    VoiceSearchButton(
                        onSpeechResult = { spokenText ->
                            query = spokenText
                            searchNow(spokenText)
                        },
                        voiceInputManager = viewModel.voiceInputManager,
                    )
                    SearchEditTextBox(
                        value = query,
                        onValueChange = { query = it },
                        onSearchClick = { searchNow(query) },
                        // Typed into with the panel's own keyboard, so the d-pad moves focus, never the
                        // cursor, and the system keyboard doesn't open
                        readOnly = true,
                        placeholder = stringResource(R.string.search_panel_placeholder),
                        iconAtEnd = true,
                        // While the panel's keyboard types, a blinking caret at the end shows the box is
                        // being typed into, and where a space was typed
                        visualTransformation = if (keyboardShown) rememberCaret(MaterialTheme.colorScheme.onPrimaryContainer) else null,
                        modifier =
                            Modifier
                                .weight(1f)
                                .focusRequester(textFieldFocusRequester)
                                .onFocusChanged { isTextFieldFocused = it.isFocused }
                                .onPreviewKeyEvent { event ->
                                    val isActivationKey = event.key in listOf(Key.DirectionCenter, Key.Enter)
                                    if (isActivationKey) {
                                        if (event.type == KeyEventType.KeyUp) {
                                            pickChoiceShown = false
                                            keyboardShown = true
                                        }
                                        true
                                    } else if (event.key == Key.DirectionRight && query.isBlank()) {
                                        // With no results to the right, right closes the panel
                                        if (event.type == KeyEventType.KeyDown) onClose()
                                        true
                                    } else {
                                        false
                                    }
                                },
                    )
                }
                // The app's own keyboard, as the system keyboard can't be placed beside the results
                // on every device. Focus stays on it until back closes it or the search key searches
                if (keyboardShown) {
                    PanelKeyboard(
                        onType = { query += it },
                        onBackspace = { query = query.dropLast(1) },
                        onClear = { query = "" },
                        onSearch = { searchNow(query) },
                        suggestions = suggestions,
                        onSuggestion = {
                            viewModel.suggestionPicked(it)
                            query = replaceCurrentWord(query, it)
                            keyboardShown = false
                            pickChoiceShown = true
                        },
                        modifier =
                            Modifier
                                .padding(vertical = Spacing.sm)
                                .focusRequester(keyboardFocusRequester),
                    )
                }
                if (pickChoiceShown) {
                    PickChoice(
                        onShowResults = { searchNow(query) },
                        onKeepTyping = {
                            pickChoiceShown = false
                            keyboardShown = true
                        },
                        showResultsFocusRequester = pickChoiceFocusRequester,
                        modifier = Modifier.padding(vertical = Spacing.sm),
                    )
                }
                recentSearches.forEachIndexed { index, recent ->
                    key(recent) {
                        RecentSearchRow(
                            text = recent,
                            onClick = {
                                query = recent
                                searchNow(recent)
                            },
                            onRemove = {
                                // Focus moves on to the next one (or the one before, at the end)
                                focusAfterRemove = index
                                viewModel.removeRecentSearch(recent)
                            },
                            modifier = Modifier.focusRequester(recentFocusRequesters.getOrElse(index) { FocusRequester.Default }),
                        )
                    }
                }
                if (recentSearches.isNotEmpty()) {
                    ClearHistoryButton(
                        onClick = viewModel::clearRecentSearches,
                        modifier = Modifier.padding(top = Spacing.md),
                    )
                }
            }
        }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .ifElse(query.isBlank(), Modifier.background(SearchPanelPageDim)),
        ) {
            if (query.isNotBlank()) {
                // The results start next to the panel, not at the screen's left edge, so rows
                // line up with the heading rather than the screen's left margin
                CompositionLocalProvider(LocalHeadlineInset provides Spacing.md) {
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
                        onQueryChange = {
                            query = it
                            // The last word removed: the results go, so focus goes back to the box
                            if (it.isBlank()) textFieldFocusRequester.tryRequestFocus()
                        },
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(top = Spacing.lg),
                    )
                }
            }
        }
    }
}

/**
 * Shown in the keyboard's place after a word suggestion is picked: show the results, or go back to
 * the keyboard and keep typing. Focus starts on show results
 */
@Composable
private fun PickChoice(
    onShowResults: () -> Unit,
    onKeepTyping: () -> Unit,
    showResultsFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = modifier.fillMaxWidth().focusGroup(),
    ) {
        PanelButton(
            onClick = onShowResults,
            modifier = Modifier.fillMaxWidth().focusRequester(showResultsFocusRequester),
        ) {
            Text(
                text = stringResource(R.string.search_show_results),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        }
        PanelButton(onClick = onKeepTyping, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.search_keep_typing),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        }
    }
}

@Composable
private fun ClearHistoryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PanelButton(onClick = onClick, modifier = modifier) {
        Text(
            text = stringResource(R.string.clear_search_history),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
        )
    }
}

/**
 * A recent search as a button. While it has focus, a button to remove it shows beside it (right)
 */
@Composable
private fun RecentSearchRow(
    text: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var rowHasFocus by remember { mutableStateOf(false) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .onFocusChanged { rowHasFocus = it.hasFocus }
                .focusGroup(),
    ) {
        // A long search is cut short (…) so the remove button still fits beside it
        PanelButton(onClick = onClick, modifier = modifier.weight(1f, fill = false)) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        }
        if (rowHasFocus) {
            PanelButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.remove_recent_search),
                    modifier =
                        Modifier
                            .padding(Spacing.sm)
                            .size(20.dp),
                )
            }
        }
    }
}

/**
 * The panel's buttons: a dim rounded box, filled with the text colour while focused
 */
@Composable
private fun PanelButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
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
        content()
    }
}

// How much of the screen's width the panel takes; the results get the rest. The panel's own
// keyboard fits this width
private const val SearchPanelWidthFraction = .3f

/**
 * The backdrop's background tint, as the backdrop draws it (see Backdrop): the theme background with
 * a colour glow in three corners
 */
private fun DrawScope.drawTint(
    base: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
) {
    drawRect(color = base)
    listOf(
        secondary to Offset(0f, 0f),
        primary to Offset(size.width, size.height),
        tertiary to Offset(size.width, 0f),
    ).forEach { (color, center) ->
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = center,
                    radius = size.width * 0.8f,
                ),
        )
    }
}

// The panel's background, near black (from the mockup)
private val SearchPanelColor = Color(0xFF12110F)

// Over the page beside the panel, until there are results
private val SearchPanelPageDim = Color.Black.copy(alpha = .5f)

/** How long the typing caret stays on, and off */
private const val CARET_BLINK_MS = 530L

/**
 * A blinking caret drawn after the text, for a box typed into with the panel's own keyboard (the
 * box itself doesn't have focus then, so it shows no cursor of its own)
 */
@Composable
private fun rememberCaret(color: Color): VisualTransformation {
    var on by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(CARET_BLINK_MS)
            on = !on
        }
    }
    return remember(on, color) { CaretTransformation(if (on) color else Color.Transparent) }
}

private class CaretTransformation(
    private val color: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val shown =
            buildAnnotatedString {
                append(text)
                withStyle(SpanStyle(color = color, fontWeight = FontWeight.Light)) { append("|") }
            }
        val length = text.length
        return TransformedText(
            shown,
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int) = offset

                override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(length)
            },
        )
    }

    override fun equals(other: Any?) = other is CaretTransformation && other.color == color

    override fun hashCode() = color.hashCode()
}
