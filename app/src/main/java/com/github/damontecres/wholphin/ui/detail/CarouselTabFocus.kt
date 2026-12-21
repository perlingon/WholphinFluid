package com.github.damontecres.wholphin.ui.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.github.damontecres.wholphin.services.NavDrawerService
import com.github.damontecres.wholphin.ui.components.TabDetails
import com.github.damontecres.wholphin.ui.main.LibraryOwnWords
import com.github.damontecres.wholphin.ui.nav.LocalNavDrawerOpen
import com.github.damontecres.wholphin.ui.tryRequestFocus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * Focus between a library page's page navigation (its row of tab buttons) and the carousels of its
 * first tab:
 * - when the page opens, focus is on the page navigation, not the carousels
 * - down from the page navigation goes to the first card of the first carousel
 * - up from the first carousel goes to the active button of the page navigation
 */
@Stable
class CarouselTabFocus internal constructor(
    /** Whether the carousels take focus for themselves, as when coming back to the page */
    val takeFocus: Boolean,
    private val scope: CoroutineScope,
) {
    /** Each new value moves focus to the first card of the first carousel */
    var focusFirstItem by mutableIntStateOf(0)
        private set

    /** Whether focus has been put on the page navigation since the page opened */
    internal var tabsFocused by mutableStateOf(false)

    /** Whether the user has moved on from the page navigation into the carousels */
    internal var userMoved = false

    /** The carousel with focus, or -1 */
    var row by mutableIntStateOf(-1)

    fun focusFirstCarousel(): Boolean {
        userMoved = true
        focusFirstItem++
        return true
    }

    /**
     * For key events of the carousels: up from the first one shows the page navigation (with
     * [showTabs]) and focuses [tab]'s button
     */
    fun onCarouselKey(
        event: KeyEvent,
        tab: TabDetails,
        showTabs: () -> Unit,
    ): Boolean {
        if (event.key != Key.DirectionUp || row != 0) return false
        if (event.type == KeyEventType.KeyDown) {
            showTabs()
            // The page navigation may only now be coming back into the layout
            scope.launch {
                repeat(10) {
                    withFrameNanos { }
                    if (tab.tabFocusRequester.tryRequestFocus()) return@launch
                }
            }
        }
        return true
    }
}

@Composable
fun rememberCarouselTabFocus(): CarouselTabFocus {
    val scope = rememberCoroutineScope()
    // Saved, so coming back to the page (where the carousels take focus again) is told apart from
    // opening it
    var opened by rememberSaveable { mutableStateOf(false) }
    val focus = remember { CarouselTabFocus(takeFocus = opened, scope = scope) }
    LaunchedEffect(Unit) { opened = true }
    return focus
}

/**
 * When the page opens, puts focus on [tab]'s button in the page navigation, once the top menu or a
 * panel no longer holds it
 */
@Composable
fun FocusPageNavigationOnOpen(
    focus: CarouselTabFocus,
    tab: TabDetails,
    showTabs: () -> Unit = {},
) {
    val currentShowTabs by rememberUpdatedState(showTabs)
    // A carousel taking focus by itself while the page opens (as its rows load) gives it back to
    // the page navigation's button, until the user has moved down into the carousels
    LaunchedEffect(focus.row, focus.tabsFocused) {
        if (focus.takeFocus || !focus.tabsFocused || focus.userMoved || focus.row < 0) return@LaunchedEffect
        currentShowTabs()
        repeat(30) {
            withFrameNanos { }
            if (tab.tabFocusRequester.tryRequestFocus()) {
                focus.row = -1
                return@LaunchedEffect
            }
        }
    }
    val menuOpen = LocalNavDrawerOpen.current
    LaunchedEffect(menuOpen) {
        if (focus.takeFocus || focus.tabsFocused || menuOpen) return@LaunchedEffect
        repeat(30) {
            withFrameNanos { }
            if (tab.tabFocusRequester.tryRequestFocus()) {
                focus.tabsFocused = true
                return@LaunchedEffect
            }
        }
    }
}

/** A library's name as the server has it, first letter in upper case */
@HiltViewModel
class LibraryNameViewModel
    @Inject
    constructor(
        private val navDrawerService: NavDrawerService,
    ) : ViewModel() {
        /**
         * The library's name: the app's own (translated) word when it is the only library of its
         * kind (as on the home page navigation), else its name from the server
         */
        fun name(libraryId: UUID): Flow<Pair<Int?, String>?> =
            navDrawerService.state.map { state ->
                val library = state.allLibraries.firstOrNull { it.itemId == libraryId } ?: return@map null
                val onlyOfItsKind = state.allLibraries.count { it.collectionType == library.collectionType } == 1
                val word = LibraryOwnWords[library.collectionType]?.takeIf { onlyOfItsKind }
                word to library.name.replaceFirstChar { it.uppercase() }
            }
    }

@Composable
fun rememberLibraryName(
    libraryId: UUID,
    viewModel: LibraryNameViewModel = hiltViewModel(),
): String? {
    val flow = remember(libraryId) { viewModel.name(libraryId) }
    val name = flow.collectAsState(null).value ?: return null
    return name.first?.let { stringResource(it) } ?: name.second
}
