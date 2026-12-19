package com.github.damontecres.wholphin.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.ui.components.BackdropGlows
import com.github.damontecres.wholphin.ui.components.BasicDialog
import com.github.damontecres.wholphin.ui.components.ConfirmDialogContent
import com.github.damontecres.wholphin.ui.components.TextButton
import com.github.damontecres.wholphin.ui.components.VoiceSearchButton
import com.github.damontecres.wholphin.ui.nav.grainTile
import com.github.damontecres.wholphin.ui.theme.LocalHeadlineInset
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import kotlinx.coroutines.delay

// Suggestions are asked for once the keys pause this long
private const val SuggestionDelayMs = 150L

/**
 * Search as a side panel over the current page, opened from Search in the top menu
 *
 * The panel on the left has the voice search button at the top, the panel's own keyboard (always
 * shown) and the recent searches, which scroll on their own under it. What is typed shows in the
 * results' heading on the right, which update live while typing. The panel opens with focus on the
 * keyboard's first key. The search options are fixed: one combined list of results, the voice
 * button shown and every type searched
 *
 * Back goes back to the keyboard (from the recent searches or the results), then closes the panel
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
    // How far the panel is in, 0 to 1, as it slides in and out (see NavDrawer)
    shown: () -> Float = { 1f },
    viewModel: SearchViewModel = hiltViewModel(key = "search_panel"),
    // Told whether something is typed, as the results' background comes and goes with it
    onQueryShownChange: (Boolean) -> Unit = {},
    // Told whether the results' opaque tint fully hides what is behind the panel
    onCoversPageChange: (Boolean) -> Unit = {},
) {
    val searchPrefs =
        viewModel.userPreferencesService.flow
            .collectAsState(preferences)
            .value.appPreferences.interfacePreferences.searchPreferences
    val recentSearches = searchPrefs.recentSearchesList
    val keyboardFocusRequester = remember { FocusRequester() }
    var keyboardHasFocus by remember { mutableStateOf(false) }
    // Each recent search's remove button
    val removeFocusRequesters = remember(recentSearches.size) { List(recentSearches.size) { FocusRequester() } }
    val recentFocusRequesters = remember(recentSearches.size) { List(recentSearches.size) { FocusRequester() } }
    // After removing a recent search, the next one's remove button takes focus (the one before, at
    // the end) once the list has updated
    var focusAfterRemove by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(recentSearches) {
        val index = focusAfterRemove ?: return@LaunchedEffect
        focusAfterRemove = null
        val target = index.coerceAtMost(recentSearches.size - 1)
        if (target < 0) {
            keyboardFocusRequester.tryRequestFocus()
            return@LaunchedEffect
        }
        // The remove button only takes focus while its row has it: first the row, then the button
        repeat(30) {
            withFrameNanos { }
            if (recentFocusRequesters.getOrNull(target)?.tryRequestFocus() == true) {
                withFrameNanos { }
                removeFocusRequesters.getOrNull(target)?.tryRequestFocus()
                return@LaunchedEffect
            }
        }
    }

    // Long press on a remove button asks before clearing the whole history
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        BasicDialog(onDismissRequest = { confirmClear = false }) {
            // The long press that opened the dialog is still held: its repeats and its release
            // mustn't press Avbryt, only a new press counts
            ConfirmDialogContent(
                title = stringResource(R.string.clear_search_history_question),
                body = null,
                onCancel = { confirmClear = false },
                onConfirm = {
                    confirmClear = false
                    viewModel.clearRecentSearches()
                    keyboardFocusRequester.tryRequestFocus()
                },
                modifier = Modifier.ignoreHeldPress(),
            )
        }
    }

    var query by rememberSaveable { mutableStateOf("") }
    // Words offered above the keyboard for the word being typed
    val typing = currentWord(query)
    val suggestions by produceState(emptyList<String>(), typing) {
        value =
            if (typing.isBlank()) {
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
    // The panel is a darker shade of the results' background: the base colour with the
    // glow of the panel's corner (top left), darkened
    val panelColor =
        remember(baseColor, tint) {
            val glow = tint.second
            lerp(lerp(baseColor, glow.copy(alpha = 1f), glow.alpha * PanelGlowShare), Color.Black, PanelDarken)
        }

    // After Sök the search is done: the caret goes, and typing again starts a new search
    var searchDone by remember { mutableStateOf(false) }
    // When the last key was typed, and the words the search found, for starting a new word
    // after a found one (see endsWithFoundWord)
    var lastKeyAt by remember { mutableLongStateOf(0L) }
    // When the keyboard was last used (any key while it has focus), so the hint doesn't change then
    var lastKeyboardUseAt by remember { mutableLongStateOf(0L) }
    val labelWords by viewModel.labelWords.collectAsState()
    val people by viewModel.searchPeople.collectAsState()
    val phrases by viewModel.searchPhrases.collectAsState()

    fun searchNow(searchQuery: String) {
        if (searchQuery.isBlank()) return
        viewModel.addRecentSearch(searchQuery)
        searchNowSignal++
        searchDone = true
    }

    // Opens with focus on the keyboard's first key. It may not be laid out on the first frame, so
    // keep trying for a few frames
    LaunchedEffect(Unit) {
        repeat(30) {
            if (keyboardHasFocus) return@LaunchedEffect
            keyboardFocusRequester.tryRequestFocus()
            withFrameNanos { }
        }
    }

    BackHandler {
        if (!keyboardHasFocus) keyboardFocusRequester.tryRequestFocus() else onClose()
    }

    // The results' background comes once something is typed (or picked, or said), not on opening
    val hasQuery = query.isNotBlank()
    LaunchedEffect(hasQuery) { onQueryShownChange(hasQuery) }
    DisposableEffect(Unit) { onDispose { onQueryShownChange(false) } }
    val resultsBackground by animateFloatAsState(
        targetValue = if (query.isNotBlank()) 1f else 0f,
        animationSpec = tween(ResultsBackgroundMillis),
        label = "resultsBackground",
    )
    // Slid fully in with the results' tint fully there: nothing behind shows (ResultsTintAlpha 1)
    val coversPage by remember {
        derivedStateOf { ResultsTintAlpha >= 1f && shown() >= 1f && resultsBackground >= 1f }
    }
    LaunchedEffect(coversPage) { onCoversPageChange(coversPage) }
    DisposableEffect(Unit) { onDispose { onCoversPageChange(false) } }
    // The panel fades away (with a short drift) while the results have focus, and the results move
    // left to take the whole width. It comes back when focus returns to it (Left at the start of a
    // row, a new search, or the search emptied)
    var collapsed by remember { mutableStateOf(false) }
    // Only with something found: a search with no hits keeps the panel out
    val searchState by viewModel.state.collectAsState()
    val hasResults =
        searchState.results.values.any { (it as? SearchResult.Success)?.items?.isNotEmpty() == true }
    LaunchedEffect(hasResults) { if (!hasResults) collapsed = false }
    val focusManager = LocalFocusManager.current
    val collapse by animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = tween(SearchPanelCollapseMillis, easing = FastOutSlowInEasing),
        label = "searchPanelCollapse",
    )
    var panelWidth by remember { mutableStateOf(0.dp) }
    val grainBrush =
        remember {
            ShaderBrush(ImageShader(grainTile(ResultsGrainContrast, ResultsGrainClumping), TileMode.Repeated, TileMode.Repeated))
        }
    val density = LocalDensity.current
    Box(
        modifier =
            modifier
                .drawBehind {
                    // The page shows through beside the panel under a dark version of the results'
                    // colour tint. Laid out over the whole screen, so the tint lines up with the
                    // backdrop's
                    // An even dark layer, as dark as the bottom of the top menu's fade, there from
                    // the moment the panel opens; the colour tint goes over it
                    val fade = shown()
                    if (fade > 0f) drawRect(color = Color.Black, alpha = ResultsDimAlpha * fade)
                    // The results' colour tint comes and goes as the panel slides
                    val background = shown() * resultsBackground
                    val alpha = ResultsTintAlpha * background
                    if (alpha > 0f) {
                        drawTint(
                            lerp(baseColor, Color.Black, ResultsDarken),
                            lerp(tint.first, Color.Black, ResultsDarken),
                            lerp(tint.second, Color.Black, ResultsDarken),
                            lerp(tint.third, Color.Black, ResultsDarken),
                            alpha,
                        )
                        // The same film grain as on the backdrop, over the tint
                        scale(scaleX = ResultsGrainSize, scaleY = ResultsGrainSize, pivot = Offset.Zero) {
                            drawRect(
                                brush = grainBrush,
                                size = Size(size.width / ResultsGrainSize, size.height / ResultsGrainSize),
                                alpha = ResultsGrainOpacity * alpha,
                                blendMode = BlendMode.Softlight,
                            )
                        }
                    }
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
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    // Over the results, which reach under it
                    .zIndex(1f)
                    .onFocusChanged { if (it.hasFocus) collapsed = false }
                    .fillMaxHeight()
                    .fillMaxWidth(SearchPanelWidthFraction)
                    .onSizeChanged { panelWidth = with(density) { it.width.toDp() } }
                    // The panel slides in as it opens; folded away it fades out with a short drift
                    .graphicsLayer {
                        translationX = -size.width * (1f - shown()) - SearchPanelFoldDrift.toPx() * collapse
                        alpha = 1f - collapse
                    }.background(panelColor)
                    .padding(start = Spacing.lg, end = Spacing.md, top = Spacing.xl)
                    .focusGroup(),
        ) {
            // The voice search button at the left
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                VoiceSearchButton(
                    onSpeechResult = { spokenText ->
                        query = spokenText
                        searchNow(spokenText)
                    },
                    voiceInputManager = viewModel.voiceInputManager,
                    buttonSize = VoiceButtonSize,
                    iconSize = VoiceIconSize,
                    primary = true,
                    modifier = Modifier.shadow(VoiceButtonShadow, CircleShape),
                )
                // Beside it, one way to search (picked at random each time the panel opens);
                // pressed, a dialog tells more
                // A new example each time the panel opens, and every 45 seconds while neither the
                // keyboard nor the hint is in use. From the library's own genres, tags and people, else one of the
                // app's own
                val fallback = stringArrayResource(R.array.search_hints)
                var example by remember { mutableStateOf(viewModel.exampleSearch() ?: fallback.random()) }
                var hintFocused by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    while (true) {
                        delay(HintChangeMillis)
                        if (hintFocused || System.currentTimeMillis() - lastKeyboardUseAt < HintChangeMillis) continue
                        val current = example
                        example =
                            generateSequence { viewModel.exampleSearch() ?: fallback.random() }
                                .take(HintChangeTries)
                                .firstOrNull { it != current } ?: current
                    }
                }
                val hint = stringResource(R.string.search_hint_format, example)
                var helpOpen by remember { mutableStateOf(false) }
                SearchHint(
                    text = hint,
                    onClick = { helpOpen = true },
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = Spacing.sm)
                            .onFocusChanged { hintFocused = it.hasFocus },
                )
                if (helpOpen) {
                    val fixed = remember { viewModel.helpExamples() }
                    val tried = remember { viewModel.triedExamples() }
                    SearchHelpDialog(
                        current = example,
                        tried = tried,
                        fixed = fixed,
                        onExample = { search ->
                            helpOpen = false
                            query = search
                            searchNow(search)
                        },
                        onDismiss = { helpOpen = false },
                    )
                }
            }
            // The app's own keyboard, as the system keyboard can't be placed beside the results on
            // every device
            PanelKeyboard(
                onType = {
                    val now = System.currentTimeMillis()
                    // After a pause, a letter after a whole word the search found (a tag, genre
                    // or person, at least a few letters long) starts a new word, so the found
                    // word stays whole. A single letter or the start of a word never counts
                    val newWord =
                        !searchDone &&
                            now - lastKeyAt >= FoundWordPauseMs &&
                            it.firstOrNull()?.isLetterOrDigit() == true &&
                            currentWord(query).length >= FoundWordMinLength &&
                            (
                                endsWithFoundWord(query, labelWords, people.keys, phrases) ||
                                    viewModel.isLibraryLabel(currentWord(query))
                            )
                    query =
                        when {
                            searchDone -> it.trimStart()
                            newWord -> "$query $it"
                            else -> query + it
                        }
                    searchDone = false
                    lastKeyAt = now
                },
                onBackspace = {
                    query = query.dropLast(1)
                    searchDone = false
                },
                onClear = {
                    query = ""
                    searchDone = false
                },
                onSearch = { searchNow(query) },
                suggestions = suggestions,
                onSuggestion = { word, required ->
                    viewModel.suggestionPicked(word, required)
                    query = replaceCurrentWord(query, word)
                    searchDone = false
                },
                modifier =
                    Modifier
                        .padding(top = Spacing.lg, bottom = Spacing.sm)
                        .onFocusChanged { keyboardHasFocus = it.hasFocus }
                        .onPreviewKeyEvent {
                            lastKeyboardUseAt = System.currentTimeMillis()
                            false
                        }.focusRequester(keyboardFocusRequester),
            )
            // The recent searches scroll on their own, under the keyboard
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .focusGroup()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = Spacing.lg),
            ) {
                recentSearches.forEachIndexed { index, recent ->
                    key(recent) {
                        RecentSearchRow(
                            text = recent,
                            onClick = {
                                query = recent
                                searchNow(recent)
                            },
                            onRemove = {
                                focusAfterRemove = index
                                viewModel.removeRecentSearch(recent)
                            },
                            onRemoveAll = { confirmClear = true },
                            focusRequester = recentFocusRequesters.getOrElse(index) { FocusRequester.Default },
                            removeFocusRequester = removeFocusRequesters.getOrElse(index) { FocusRequester.Default },
                        )
                    }
                }
            }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    // Laid out wider by how far they move, once, and moved left as the panel
                    // fades away (only drawn in another place, nothing laid out again)
                    .layout { measurable, constraints ->
                        val shift = resultsShift(panelWidth)
                        val wide = constraints.maxWidth + shift
                        val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
                        layout(constraints.maxWidth, placeable.height) { placeable.place(0, 0) }
                    }.graphicsLayer { translationX = -resultsShift(panelWidth) * collapse }
                    // Beside the panel, not under it
                    .padding(start = panelWidth)
                    // The results go with the tint as the panel closes, rather than staying until
                    // it has gone (they fade out in the first part of the slide)
                    .graphicsLayer { alpha = ((shown() - ResultsFadeStart) / (1f - ResultsFadeStart)).coerceIn(0f, 1f) }
                    .onFocusChanged { if (it.hasFocus && hasResults) collapsed = true }
                    // Left at the start of a row, where there is nothing more to the left in the
                    // results, brings the panel back with focus on the keyboard
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                            if (!focusManager.moveFocus(FocusDirection.Left)) keyboardFocusRequester.tryRequestFocus()
                            true
                        } else {
                            false
                        }
                    }.focusProperties {
                        // Left at the start of a row brings the panel back, with focus on the keyboard
                        onExit = {
                            if (requestedFocusDirection == FocusDirection.Left) {
                                keyboardFocusRequester.tryRequestFocus()
                                cancelFocusChange()
                            }
                        }
                    }
                    // One group, so the rule above is for leaving the results, not for each card
                    .focusGroup(),
        ) {
            if (query.isNotBlank()) {
                // The results start next to the panel, not at the screen's left edge, so rows
                // line up with the heading rather than the screen's left margin
                CompositionLocalProvider(
                    LocalHeadlineInset provides SearchResultsEdgeInset,
                    LocalResultsHiddenEnd provides { with(density) { resultsShift(panelWidth) * (1f - collapse) } },
                ) {
                    SearchPage(
                        initialQuery = query,
                        userPreferences = preferences,
                        viewModel = viewModel,
                        externalQuery = query,
                        searchNowSignal = searchNowSignal,
                        // A caret after the words while the keyboard is in use
                        showCaret = keyboardHasFocus && !searchDone,
                        onOpenResult = {
                            viewModel.addRecentSearch(query)
                            onOpenResult()
                        },
                        onQueryChange = {
                            query = it
                            // The last word removed: the results go, so focus goes back to the keyboard
                            if (it.isBlank()) keyboardFocusRequester.tryRequestFocus()
                        },
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(top = Spacing.lg),
                    )
                }
            } else if (keyboardHasFocus) {
                // Nothing typed yet: the caret alone, where the heading's first word will be
                TypingCaret(
                    Modifier.padding(start = Spacing.md + Spacing.md, top = Spacing.lg + Spacing.sm + Spacing.sm),
                )
            }
        }
    }
}

/** A short hint on what to search for, beside the voice button; pressed, it opens the help */
@Composable
private fun SearchHint(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        // Focused like the plot on the detail pages: a faint plate, the text stays light
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = HintAlpha),
                focusedContainerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = .4f),
                focusedContentColor = MaterialTheme.colorScheme.onSurface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier,
    ) {
        // Always two lines tall, so the keyboard below doesn't move when an example needs two; one
        // line sits in the middle
        val style = MaterialTheme.typography.bodyLarge
        val twoLines = with(LocalDensity.current) { (style.lineHeight * 2).toDp() }
        // A new example fades out the old one
        Crossfade(targetState = text, animationSpec = tween(HintFadeMillis), label = "searchHint") { shown ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs)
                        .height(twoLines),
            ) {
                Text(
                    text = shown,
                    style = style,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * More on how to search: a few whole searches, each with a short note on what it shows, and how
 * the heading's words work. [person] and [collection] are filled in from the library; an example
 * that needs one the library hasn't got is left out
 */
@Composable
private fun SearchHelpDialog(
    current: String,
    tried: List<HintExample>,
    fixed: List<HintExample>,
    onExample: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // The example the hint shows now first, so it is found here again; then the library's own
    // tried examples, one of each kind, then the app's own (also tried) of other kinds
    val shown = tried.firstOrNull { it.text == current } ?: fixed.firstOrNull { it.text == current } ?: HintExample(current, "")
    val ownKinds =
        tried
            .filter { it.note != shown.note }
            .distinctBy { it.note }
            .shuffled()
            .take(HELP_TRIED_EXAMPLES - 1)
    val kinds = ownKinds.map { it.note } + shown.note
    val examples =
        (listOf(shown) + ownKinds + fixed.filter { it.note !in kinds })
            .distinctBy { it.text.lowercase() }
            .take(HELP_EXAMPLES)
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = HelpMutedAlpha)
    // Wider than a dialog usually is, so the examples show whole
    BasicDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.padding(Spacing.lg).widthIn(max = HelpDialogWidth),
        ) {
            Text(
                text = stringResource(R.string.search_help_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.search_help_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
            )
            examples.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    pair.forEach { (search, note) ->
                        Column(modifier = Modifier.weight(1f)) {
                            // Pressed: searched straight away
                            Surface(
                                onClick = { onExample(search) },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                                colors =
                                    ClickableSurfaceDefaults.colors(
                                        containerColor = Color.White.copy(alpha = .12f),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                                        focusedContentColor = MaterialTheme.colorScheme.surface,
                                    ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            ) {
                                Text(
                                    text = search,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                color = muted,
                                modifier = Modifier.padding(start = Spacing.sm, top = 2.dp),
                            )
                        }
                    }
                    // An odd last example keeps its column's width
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Text(
                text = stringResource(R.string.search_help_heading_tip),
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            val okFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { okFocus.tryRequestFocus() }
            TextButton(
                stringRes = R.string.search_help_ok,
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End).focusRequester(okFocus),
            )
        }
    }
}

/**
 * Whether [query] ends with a whole word or phrase the search found: a tag or genre, a person or a
 * tag of several words
 */
private fun endsWithFoundWord(
    query: String,
    labelWords: Set<String>,
    people: Set<String>,
    phrases: Set<String>,
): Boolean {
    if (query.isBlank() || query.last().isWhitespace()) return false
    val text = query.lowercase()
    return (labelWords + people + phrases).any { found ->
        found.length >= FoundWordMinLength &&
            text.endsWith(found) &&
            text.length.let { it == found.length || !text[it - found.length - 1].isLetterOrDigit() }
    }
}

// How long a pause after a found word makes the next letter start a new word, and how long that
// word must be
private const val FoundWordPauseMs = 2000L
private const val FoundWordMinLength = 3

// The help dialog's muted text, and how many examples it shows (of them, at most how many of the
// library's own tried ones)
private const val HelpMutedAlpha = .6f
private const val HELP_EXAMPLES = 8
private const val HELP_TRIED_EXAMPLES = 5

// The hint's text colour beside the voice button, and the help dialog's width
private const val HintAlpha = .7f

// How often the hint shows a new example (unless the keyboard was used meanwhile or the hint has
// focus), how many tries to get a different one, and how long the change fades
private const val HintChangeMillis = 45_000L
private const val HintChangeTries = 5
private const val HintFadeMillis = 1200
private val HelpDialogWidth = 800.dp

/**
 * A recent search as a pill. While its row has focus, a button to remove it shows before it (left);
 * the space for it is kept, so the pills line up
 */
@Composable
private fun RecentSearchRow(
    text: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onRemoveAll: () -> Unit,
    focusRequester: FocusRequester,
    removeFocusRequester: FocusRequester,
) {
    var rowHasFocus by remember { mutableStateOf(false) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { rowHasFocus = it.hasFocus }
                .focusGroup(),
    ) {
        Box(modifier = Modifier.size(RemoveButtonSize)) {
            if (rowHasFocus) {
                PanelButton(
                    onClick = onRemove,
                    onLongClick = onRemoveAll,
                    shape = CircleShape,
                    transparent = true,
                    modifier = Modifier.fillMaxSize().focusRequester(removeFocusRequester),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.remove_recent_search),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        // A long search is cut short (…)
        PanelButton(
            onClick = onClick,
            shape = CircleShape,
            modifier = Modifier.weight(1f, fill = false).focusRequester(focusRequester),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        }
    }
}

/**
 * The panel's buttons: a dim box (or none), filled with the text colour while focused
 */
@Composable
private fun PanelButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(8.dp),
    transparent: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (transparent) Color.Transparent else Color.White.copy(alpha = .12f),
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

private val VoiceButtonSize = 40.dp
private val VoiceIconSize = 24.sp
private val VoiceButtonShadow = 4.dp
private val RemoveButtonSize = 40.dp

// How much of the screen's width the panel takes; the results get the rest. The panel's own
// keyboard fits this width
private const val SearchPanelWidthFraction = .3f

// How far the panel still is in when the results have faded out as it closes (my guess)
private const val ResultsFadeStart = .5f

// How fast the panel fades away and back, and the results move (my guess)
private const val SearchPanelCollapseMillis = 220

// Where the results' headings are with the panel faded away: this far from the screen's edge (my guess)
private val SearchResultsEdgeInset = Spacing.xl

/** How far the results move left (px) as the panel fades away: from beside it to the screen's edge */
private fun Density.resultsShift(panelWidth: Dp): Int = panelWidth.roundToPx()

// How far the panel drifts left as it fades away (my guess)
private val SearchPanelFoldDrift = Spacing.xl

/**
 * The backdrop's background tint, as the backdrop draws it (see Backdrop): the theme background with
 * a colour glow in three corners
 */
private fun DrawScope.drawTint(
    base: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    alpha: Float,
) {
    drawRect(color = base, alpha = alpha)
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
            alpha = alpha,
        )
    }
}

// How much of the corner glow the panel's colour takes, and how much darker than the results it is
private const val PanelGlowShare = .6f
private const val PanelDarken = .55f

// How strongly the results' colour tint shows over the page, and how much darker than the
// backdrop's tint it is
private const val ResultsTintAlpha = 1f

// How dark the even layer behind the results is (as the bottom of the top menu's fade, TopMenuFade)
private const val ResultsDimAlpha = .74f

// The film grain over the results' tint, as on the backdrop (Backdrop's grain values)
private const val ResultsGrainOpacity = .3f
private const val ResultsGrainSize = .28f
private const val ResultsGrainContrast = .35f
private const val ResultsGrainClumping = .45f

// How fast the results' background comes once something is typed
private const val ResultsBackgroundMillis = 300
private const val ResultsDarken = .25f

/**
 * Ignores the OK press that was already held down when this appeared (its repeats and its
 * release), so a long press that opened a dialog doesn't also press the dialog's first button
 */
private fun Modifier.ignoreHeldPress(): Modifier =
    composed {
        var newPress by remember { mutableStateOf(false) }
        onPreviewKeyEvent { event ->
            val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
            when {
                !ok || newPress -> {
                    false
                }

                event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 -> {
                    newPress = true
                    false
                }

                else -> {
                    true
                }
            }
        }
    }
