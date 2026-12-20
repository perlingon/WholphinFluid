package com.github.damontecres.wholphin.ui.nav

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.DrawerState
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.NavigationDrawerScope
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.JellyfinServer
import com.github.damontecres.wholphin.data.model.JellyfinUser
import com.github.damontecres.wholphin.preferences.AppThemeColors
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.BackdropService
import com.github.damontecres.wholphin.services.MusicService
import com.github.damontecres.wholphin.services.NavDrawerService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.SetupDestination
import com.github.damontecres.wholphin.services.SetupNavigationManager
import com.github.damontecres.wholphin.ui.LocalFocusReturn
import com.github.damontecres.wholphin.ui.components.TimeDisplay
import com.github.damontecres.wholphin.ui.launchDefault
import com.github.damontecres.wholphin.ui.main.menuLabel
import com.github.damontecres.wholphin.ui.preferences.PreferenceScreenOption
import com.github.damontecres.wholphin.ui.search.SearchPanel
import com.github.damontecres.wholphin.ui.search.SearchViewModel
import com.github.damontecres.wholphin.ui.theme.LocalTheme
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.toServerString
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.libraryKindOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.model.api.CollectionType
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class NavDrawerViewModel
    @Inject
    constructor(
        private val api: ApiClient,
        private val navDrawerService: NavDrawerService,
        val navigationManager: NavigationManager,
        val setupNavigationManager: SetupNavigationManager,
        val backdropService: BackdropService,
        private val musicService: MusicService,
    ) : ViewModel() {
        val serviceState = navDrawerService.state

        private val _state = MutableStateFlow(NavDrawerState())
        val state: StateFlow<NavDrawerState> = _state

        fun onClickDrawerItem(
            index: Int,
            item: NavDrawerItem,
        ) {
            when (item) {
                NavDrawerItem.Favorites -> {
                    setIndex(index)
                    navigationManager.navigateToFromDrawer(
                        Destination.Favorites,
                    )
                }

                NavDrawerItem.More -> {
                    setShowMore(!state.value.moreExpanded)
                }

                NavDrawerItem.Discover -> {
                    setIndex(index)
                    navigationManager.navigateToFromDrawer(
                        Destination.Discover,
                    )
                }

                is ServerNavDrawerItem -> {
                    setIndex(index)
                    navigationManager.navigateToFromDrawer(item.destination)
                }
            }
        }

        fun setIndex(index: Int) {
            _state.update { it.copy(selectedIndex = index) }
        }

        fun setShowMore(value: Boolean) {
            _state.update { it.copy(moreExpanded = value) }
        }

        fun getUserImage(user: JellyfinUser): String = api.imageApi.getUserImageUrl(user.id)

        /**
         * Determine which nav drawer item should be highlighted as currently selected
         */
        fun updateSelectedIndex() {
            viewModelScope.launchDefault {
                val asDestinations =
                    buildList {
                        addAll(serviceState.value.items)
                        addAll(serviceState.value.moreItems)
                    }.map {
                        when (it) {
                            is ServerNavDrawerItem -> it.destination
                            is NavDrawerItem.Favorites -> Destination.Favorites
                            is NavDrawerItem.Discover -> Destination.Discover
                            else -> null
                        }
                    }

                val backstack = navigationManager.backStack.toList().reversed()
                for (i in 0..<backstack.size) {
                    val key = backstack[i]
                    val index =
                        if (key is Destination.Home) {
                            HOME_INDEX
                        } else if (key is Destination.Search) {
                            SEARCH_INDEX
                        } else if (key is Destination.NowPlaying) {
                            NOW_PLAYING_INDEX
                        } else {
                            val idx = asDestinations.indexOf(key)
                            if (idx >= 0) {
                                idx
                            } else {
                                null
                            }
                        }
                    Timber.v("Found $index => $key")
                    if (index != null) {
                        _state.update { it.copy(selectedIndex = index) }
                        break
                    }
                }
            }
        }

        fun navigateToSetup(userList: SetupDestination) {
            viewModelScope.launchDefault {
                musicService.stop()
                setupNavigationManager.navigateTo(userList)
            }
        }
    }

data class NavDrawerState(
    val selectedIndex: Int = -1,
    val moreExpanded: Boolean = false,
)

/**
 * An item that can be shown in the nav drawer
 *
 * Some are built-in such as Favorites. Others are created dynamically for libraries.
 */
sealed interface NavDrawerItem {
    val id: String

    fun name(context: Context): String

    object Favorites : NavDrawerItem {
        override val id: String
            get() = "a_favorites"

        override fun name(context: Context): String = context.getString(R.string.favorites)
    }

    object More : NavDrawerItem {
        override val id: String
            get() = "a_more"

        override fun name(context: Context): String = context.getString(R.string.more)
    }

    object Discover : NavDrawerItem {
        override val id: String
            get() = "a_discover"

        override fun name(context: Context): String = context.getString(R.string.discover)
    }
}

/**
 * A server provided nav drawer item, typically a library
 */
data class ServerNavDrawerItem(
    val itemId: UUID,
    val name: String,
    val destination: Destination,
    val type: CollectionType,
) : NavDrawerItem {
    override val id: String = getId(itemId)

    // Libraries with a common default name, such as "Movies" or "Shows", show it in the app's
    // language; any other name is shown as it is
    override fun name(context: Context): String = libraryKindOf(name)?.let { context.getString(it.nameRes) } ?: name

    companion object {
        fun getId(itemId: UUID) = "s_" + itemId.toServerString()
    }
}

private const val HOME_INDEX = -1
private const val SEARCH_INDEX = -2
private const val NOW_PLAYING_INDEX = -3

/**
 * The main menu along the top of the screen (see [TopMenu]): Search, Start, Movies, Shows, Settings, with [content] (the pages) beneath it,
 * and the search side panel (see [SearchPanel]) over them while it's open
 *
 * The menu is hidden until pressing up at the top of a page, or back on the home page. It's shown,
 * with focus, when the app starts. The menu stays in place while pages change beneath it. [hidden]
 * is for full screen pages, which get the whole screen and no menu
 *
 * Pages that have tabs show them as a tab row on the page: the menu has no submenus
 */
@Composable
fun NavDrawer(
    destination: Destination,
    preferences: UserPreferences,
    user: JellyfinUser,
    server: JellyfinServer,
    onClearBackdrop: () -> Unit,
    modifier: Modifier = Modifier,
    openOnStart: Boolean = false,
    onOpenedOnStart: () -> Unit = {},
    hidden: Boolean = false,
    settingsOpen: Boolean = false,
    onTopMenuFocusChange: (Boolean) -> Unit = {},
    // Told when the search panel's results fully hide the page and backdrop (see SearchPanel)
    onPageCoveredChange: (Boolean) -> Unit = {},
    viewModel: NavDrawerViewModel =
        hiltViewModel(
            LocalView.current.findViewTreeViewModelStoreOwner()!!,
            key = "${server.id}_${user.id}", // Keyed to the server & user to ensure its reset when switching either
        ),
    content: @Composable (Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // The search panel's model is made at start, not when the panel first opens, so its example
    // searches are ready (and saved) before the panel is used
    val searchViewModel: SearchViewModel = hiltViewModel(key = "search_panel_${server.id}_${user.id}")
    val serviceState by viewModel.serviceState.collectAsState()
    val state by viewModel.state.collectAsState()
    // A negative index is a built-in page, >=0 is a library
    val selectedIndex = state.selectedIndex

    // The current page's item in the menu, and the search item
    val selectedFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }
    // Set just before focus is moved into the menu on purpose (when the app starts, back on the
    // home page, closing the search panel); otherwise only moving up from the page reaches it
    var menuFocusAllowed by remember { mutableStateOf(false) }

    fun focusMenu(requester: FocusRequester) {
        menuFocusAllowed = true
        requester.tryRequestFocus()
    }

    var menuHasFocus by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    // Counts the times the search panel closed, for the page to focus again what it had before
    var focusReturn by remember { mutableIntStateOf(0) }
    // The search panel or the settings panel is open over the page
    val panelOpen = searchOpen || settingsOpen
    val currentSettingsOpen by rememberUpdatedState(settingsOpen)
    // The backdrop isn't dimmed: the top menu and the search panel have their own fades over the
    // page (TopMenuFade, SearchPanelFade), and the settings panel keeps it as it is
    LaunchedEffect(Unit) { onTopMenuFocusChange(false) }

    // While the menu has focus, the rest of the UI moves down out of its way and a dark fade comes
    // in over it
    var menuHeight by remember { mutableIntStateOf(0) }
    val menuReveal by animateFloatAsState(
        // Not while the search panel is open: the panel and the menu are shown apart, even while
        // focus passes through the menu on its way into the panel
        targetValue = if (menuHasFocus && !searchOpen) 1f else 0f,
        animationSpec = spring(stiffness = DrawerAnimationStiffness),
        label = "topMenuReveal",
    )
    // The page stays moved down while the settings panel is open (opened from the menu), so it
    // doesn't move under the panel; the menu itself hides
    val pageReveal by animateFloatAsState(
        targetValue = if ((menuHasFocus || settingsOpen) && !searchOpen) 1f else 0f,
        animationSpec = spring(stiffness = DrawerAnimationStiffness),
        label = "pageBelowTopMenu",
    )
    val belowTopMenu =
        Modifier.graphicsLayer {
            translationY = pageReveal * menuHeight
        }

    // The page area, to move focus into it
    val contentFocusRequester = remember { FocusRequester() }
    var contentHasFocus by remember { mutableStateOf(false) }
    // While the menu or the search panel has focus, the page can't take focus for itself (eg when
    // its content finishes loading), only once it's moved there on purpose
    var releaseToContent by remember { mutableStateOf(false) }
    // After choosing a page in the menu, move on into the page once it has opened
    var enterPageOnArrival by remember { mutableStateOf(false) }

    // Move focus from the menu into the page. The page may still be loading with nothing to
    // focus, so if it can't take focus straight away, focus is taken out of the menu (which hides
    // it), and the page is tried until it can take it
    suspend fun enterPage() {
        releaseToContent = true
        var frames = 0
        while (!contentHasFocus && frames++ < 180) {
            contentFocusRequester.tryRequestFocus()
            if (frames == 10 && menuHasFocus) focusManager.clearFocus(force = true)
            withFrameNanos { }
        }
    }

    LaunchedEffect(destination) {
        viewModel.updateSelectedIndex()
        if (enterPageOnArrival) {
            enterPageOnArrival = false
            enterPage()
        }
    }
    LaunchedEffect(menuHasFocus) {
        if (menuHasFocus) menuFocusAllowed = false
    }
    LaunchedEffect(menuHasFocus, panelOpen) {
        if (!menuHasFocus && !panelOpen) releaseToContent = false
    }
    // Full screen pages have no menu
    LaunchedEffect(hidden) {
        if (hidden) searchOpen = false
    }

    // When the app starts, the menu is shown with focus on the current page's item. Its items may
    // not be laid out on the first frame, so keep trying for a few frames
    LaunchedEffect(Unit) {
        if (openOnStart) {
            onOpenedOnStart.invoke()
            repeat(30) {
                if (menuHasFocus) return@LaunchedEffect
                focusMenu(selectedFocusRequester)
                withFrameNanos { }
            }
        }
    }

    fun openPage(
        index: Int,
        item: NavDrawerItem,
    ) {
        if (selectedIndex == index && item.itemDestination == destination) {
            // Already open: just go into it
            scope.launch { enterPage() }
        } else {
            enterPageOnArrival = true
            viewModel.onClickDrawerItem(index, item)
        }
    }

    // Read when clicked: a button may keep the click handler from when it was first shown
    val currentDestination by rememberUpdatedState(destination)

    fun openHome() {
        viewModel.setIndex(HOME_INDEX)
        if (currentDestination is Destination.Home) {
            // Already home: the menu just closes and focus goes back into the page
            scope.launch { enterPage() }
        } else {
            enterPageOnArrival = true
            viewModel.navigationManager.goToHome()
        }
    }

    // The navigation menu's items as arranged in the settings, like the home page's page navigation
    val pages =
        serviceState.items.mapIndexedNotNull { index, item ->
            if (item.itemDestination == null) return@mapIndexedNotNull null
            TopMenuPage(
                label = item.menuLabel(context, serviceState.allLibraries),
                selected = selectedIndex == index,
                onClick = { openPage(index, item) },
            )
        }

    // The search panel is open and shown
    val searchShown = searchOpen && !hidden
    // Something is typed in the search panel: its results' background is shown (see SearchPanel)
    var searchHasQuery by remember { mutableStateOf(false) }
    Box(
        modifier = modifier,
    ) {
        CompositionLocalProvider(
            LocalNavDrawerOpen provides (menuHasFocus || panelOpen),
            LocalSidePanelOpen provides panelOpen,
            // The pages' side margins, inside each page rather than around the page area, so a
            // page fading in or out (drawn through a layer) isn't cut at the margins
            LocalPageMargins provides if (hidden) PaddingValues() else PaddingValues(start = Spacing.sm, end = Spacing.md),
            LocalTopMenuReveal provides { pageReveal },
            LocalOpenSearch provides { searchOpen = true },
            LocalFocusReturn provides focusReturn,
        ) {
            content(
                Modifier
                    .fillMaxSize()
                    .then(belowTopMenu)
                    .focusProperties {
                        onEnter = {
                            if (requestedFocusDirection == FocusDirection.Enter &&
                                // The settings panel is part of the pages, so it may take focus
                                (menuHasFocus || searchOpen) &&
                                !releaseToContent
                            ) {
                                cancelFocusChange()
                            }
                        }
                    }.onFocusChanged { contentHasFocus = it.hasFocus }
                    .onKeyEvent { event ->
                        // Keys the page didn't use. Left at the start of a page (a row at its first
                        // card, and so on) opens the search panel, as it used to open the nav
                        // drawer; up at its top goes into the top menu
                        if (hidden || panelOpen || event.type != KeyEventType.KeyDown) {
                            return@onKeyEvent false
                        }
                        when (event.key) {
                            Key.DirectionLeft -> {
                                if (!focusManager.moveFocus(FocusDirection.Left)) searchOpen = true
                                true
                            }

                            Key.DirectionUp -> {
                                if (!focusManager.moveFocus(FocusDirection.Up)) focusMenu(selectedFocusRequester)
                                true
                            }

                            else -> {
                                false
                            }
                        }
                    }.focusRequester(contentFocusRequester)
                    .focusGroup(),
            )
        }
        // After the pages, so these take priority over going back a page
        // Back on the home page shows the menu; another back press there quits the app
        BackHandler(enabled = !hidden && !menuHasFocus && !panelOpen && destination is Destination.Home) {
            focusMenu(selectedFocusRequester)
        }
        // Back in the settings panel goes back a settings screen, and from the first one closes the
        // panel (focus back on Settings in the menu). Not left to the page navigation, which can
        // let back quit the app while the panel is open over the home page
        BackHandler(enabled = settingsOpen) {
            viewModel.navigationManager.goBack()
            scope.launch {
                // Once the panel has gone
                repeat(30) {
                    withFrameNanos { }
                    if (!currentSettingsOpen) {
                        focusMenu(settingsFocusRequester)
                        return@launch
                    }
                }
            }
        }
        // Back from the menu, on other pages, goes back down into the page
        BackHandler(enabled = !hidden && menuHasFocus && destination !is Destination.Home) {
            scope.launch { enterPage() }
        }
        if (!hidden) {
            // Over the page, under the menu: darker towards the bottom
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = menuReveal }
                        .drawBehind { drawRect(TopMenuFade) },
            )
            TopMenu(
                reveal = menuReveal,
                pages = pages,
                homeSelected = selectedIndex == HOME_INDEX,
                onHome = ::openHome,
                onSearch = { searchOpen = true },
                onSettings = {
                    // The settings panel takes focus from the menu once it opens
                    releaseToContent = true
                    viewModel.navigationManager.navigateTo(
                        Destination.Settings(PreferenceScreenOption.BASIC),
                    )
                },
                selectedFocusRequester = selectedFocusRequester,
                searchFocusRequester = searchFocusRequester,
                settingsFocusRequester = settingsFocusRequester,
                canEnter = { menuFocusAllowed || ((contentHasFocus || menuHasFocus) && !searchOpen) },
                onFocusChange = { menuHasFocus = it },
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .onSizeChanged { menuHeight = it.height },
            )
        }
        val cornerNoteItem by ScreenCornerNote.item
        val cornerNoteDetail by ScreenCornerNote.detail
        val cornerNote = cornerNoteItem ?: cornerNoteDetail
        // Neither the clock nor the badge in its place while the settings panel is open, or once
        // something is typed in the search panel (when its results' background comes)
        val cornerShown = !hidden && !(searchShown && searchHasQuery) && !settingsOpen
        if (cornerShown && cornerNote != null) {
            // In the clock's place, hidden like it while the menu is shown
            ScreenCornerNoteBadge(
                item = cornerNote,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(vertical = Spacing.xl, horizontal = Spacing.xxl)
                        .graphicsLayer { alpha = 1f - menuReveal },
            )
        } else if (cornerShown && preferences.appPreferences.interfacePreferences.showClock) {
            // Dark on a light backdrop. Hidden while the menu is shown, where Settings is
            TimeDisplay(
                color = BackdropContrast.clockText(),
                // Where the editorial badge is (TimeDisplay adds Spacing.md / Spacing.lg itself)
                modifier =
                    Modifier
                        .padding(top = Spacing.xl - Spacing.md, end = Spacing.xxl - Spacing.lg)
                        .graphicsLayer { alpha = 1f - menuReveal },
            )
        }
        AnimatedVisibility(
            visible = !hidden && searchOpen,
            // No fade: the panel slides in from the left and back out again
            enter = EnterTransition.None,
            exit = ExitTransition.None,
        ) {
            val shown by transition.animateFloat(
                transitionSpec = { tween(SearchPanelSlideMillis, easing = FastOutSlowInEasing) },
                label = "searchPanelSlide",
            ) { if (it == EnterExitState.Visible) 1f else 0f }
            SearchPanel(
                shown = { shown },
                preferences = preferences,
                onClose = {
                    searchOpen = false
                    releaseToContent = true
                    // Back into the page, where focus was before: pages that remember their focused
                    // row focus it again. Others get focus on the page as a whole; the top menu stays
                    // hidden
                    focusReturn++
                    scope.launch {
                        repeat(FOCUS_RETURN_FRAMES) {
                            withFrameNanos { }
                            if (contentHasFocus) return@launch
                        }
                        enterPage()
                    }
                },
                onOpenResult = {
                    // The result's page takes focus once it has opened
                    releaseToContent = true
                    searchOpen = false
                },
                modifier = Modifier.fillMaxSize(),
                viewModel = searchViewModel,
                onQueryShownChange = { searchHasQuery = it },
                onCoversPageChange = onPageCoveredChange,
            )
        }
    }
}

@Composable
fun NavigationDrawerScope.IconNavItem(
    text: String,
    onClick: () -> Unit,
    selected: Boolean,
    drawerOpen: Boolean,
    modifier: Modifier = Modifier,
    subtext: String? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val focused by interactionSource.collectIsFocusedAsState()
    NavigationDrawerItem(
        modifier = modifier,
        selected = false,
        onClick = onClick,
        supportingContent =
            subtext?.let {
                {
                    Text(
                        text = it,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
        interactionSource = interactionSource,
    ) {
        NavItemText(text, navItemColor(selected, focused, drawerOpen))
    }
}

@Composable
fun NavigationDrawerScope.NavItem(
    library: NavDrawerItem,
    onClick: () -> Unit,
    selected: Boolean,
    drawerOpen: Boolean,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    containerColor: Color = Color.Transparent,
    onRight: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val focused by interactionSource.collectIsFocusedAsState()
    NavigationDrawerItem(
        modifier =
            modifier.onPreviewKeyEvent {
                if (onRight != null && it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight) {
                    onRight()
                    true
                } else {
                    false
                }
            },
        selected = false,
        onClick = onClick,
        colors = navDrawerItemColors(containerColor),
        interactionSource = interactionSource,
    ) {
        NavItemText(
            library.name(context),
            navItemColor(selected, focused, drawerOpen),
            showChevron = library.hasSubmenu,
        )
    }
}

// Nav drawer item names are upper case, in a heavier weight
internal val NavItemFontWeight = FontWeight.SemiBold
internal val NavItemLetterSpacing = 1.sp

/**
 * A nav drawer item's name: right-aligned, coloured to show whether it is focused or the current page
 */
@Composable
internal fun NavItemText(
    text: String,
    color: Color,
    showChevron: Boolean = false,
    showBackChevron: Boolean = false,
    style: TextStyle = MaterialTheme.typography.titleLarge,
) {
    // The chevrons are sized for titleLarge, and scale with a smaller or larger text
    val baseFontSize = MaterialTheme.typography.titleLarge.fontSize
    val chevronSize =
        if (style.fontSize.isSp && baseFontSize.isSp) {
            NavItemChevronSize * (style.fontSize.value / baseFontSize.value)
        } else {
            NavItemChevronSize
        }
    // A chevron after the name shows that the item opens a submenu; one before it (pointing left)
    // that it goes back out of one
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.End),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (showBackChevron) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = color,
                modifier =
                    Modifier
                        .size(chevronSize)
                        .rotate(180f),
            )
        }
        Text(
            text = text.uppercase(),
            color = color,
            style = style,
            fontWeight = NavItemFontWeight,
            letterSpacing = NavItemLetterSpacing,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (showChevron) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(chevronSize),
            )
        }
    }
}

internal val NavItemChevronSize = 20.dp

/**
 * Whether this item's page has tabs, which show as a submenu in the drawer
 */
val NavDrawerItem.hasSubmenu: Boolean
    get() =
        when (this) {
            NavDrawerItem.Discover -> {
                true
            }

            is ServerNavDrawerItem -> {
                type == CollectionType.MOVIES ||
                    type == CollectionType.TVSHOWS ||
                    type == CollectionType.MUSIC ||
                    type == CollectionType.LIVETV
            }

            else -> {
                false
            }
        }

/**
 * Whether the nav drawer is open, for pages that should hold back from taking focus while it is
 */
val LocalNavDrawerOpen = compositionLocalOf { false }

/** The side margins of the pages under the top menu (see NavDrawer) */
val LocalPageMargins = compositionLocalOf { PaddingValues() }

/** Whether the search or settings panel is open over the page (focus has gone to it) */
val LocalSidePanelOpen = compositionLocalOf { false }

/** Opens the search panel, as Search in the top menu does */
val LocalOpenSearch = compositionLocalOf<() -> Unit> { {} }

/** How far the top menu is shown, from 0 (hidden) to 1, for parts of a page that hide meanwhile */
val LocalTopMenuReveal = compositionLocalOf<() -> Float> { { 0f } }

// How long the search panel takes to slide in or out
private const val SearchPanelSlideMillis = 300

// Frames the page gets to focus its remembered row after the search panel closed, before focus is
// put on the page as a whole
private const val FOCUS_RETURN_FRAMES = 6

/** The dark fade over the page while the top menu is shown */
private val TopMenuFade =
    Brush.verticalGradient(
        0f to Color.Black.copy(alpha = .18f),
        1f to Color.Black.copy(alpha = .74f),
    )

/**
 * The text colour of a nav drawer item. Items have no background, so this is all that shows focus:
 * the focused item takes the theme's focus colour, the current page's item is brighter than the rest
 */
@Composable
@ReadOnlyComposable
fun navItemColor(
    selected: Boolean,
    focused: Boolean,
    drawerOpen: Boolean,
): Color {
    val color =
        when {
            focused -> {
                when (LocalTheme.current) {
                    AppThemeColors.BOLD_BLUE,
                    AppThemeColors.OLED_BLACK,
                    -> MaterialTheme.colorScheme.primary

                    else -> MaterialTheme.colorScheme.border
                }
            }

            selected -> {
                MaterialTheme.colorScheme.onSurface
            }

            else -> {
                MaterialTheme.colorScheme.onSurface.copy(alpha = NavItemUnselectedAlpha)
            }
        }
    return if (drawerOpen) color else color.copy(alpha = color.alpha * .5f)
}

// How bright the items that aren't the current page are
internal const val NavItemUnselectedAlpha = .6f

val DrawerState.isOpen: Boolean get() = this.currentValue.isOpen

val DrawerValue.isOpen: Boolean get() = this == DrawerValue.Open
