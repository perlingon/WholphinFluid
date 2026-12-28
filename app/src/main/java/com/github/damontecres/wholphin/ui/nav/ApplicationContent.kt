package com.github.damontecres.wholphin.ui.nav

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay
import com.github.damontecres.wholphin.data.model.JellyfinServer
import com.github.damontecres.wholphin.data.model.JellyfinUser
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.BackdropService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import dagger.hilt.android.lifecycle.HiltViewModel
import org.jellyfin.sdk.model.api.BaseItemKind
import javax.inject.Inject

// Top scrim configuration for text readability (clock, season tabs)
const val TOP_SCRIM_ALPHA = 0.55f
const val TOP_SCRIM_END_FRACTION = 0.25f // Fraction of backdrop image height

@HiltViewModel
class ApplicationContentViewModel
    @Inject
    constructor(
        val backdropService: BackdropService,
    ) : ViewModel() {
        fun clearBackdrop() {
            viewModelScope.launchIO { backdropService.clearBackdrop() }
        }
    }

/**
 * This is generally the root composable of the of the app
 *
 * Here the navigation backstack is used and pages are rendered below the top menu or full screen
 */
@Composable
fun ApplicationContent(
    server: JellyfinServer,
    user: JellyfinUser,
    navigationManager: NavigationManager,
    preferences: UserPreferences,
    modifier: Modifier = Modifier,
    enableTopScrim: Boolean = true,
    viewModel: ApplicationContentViewModel = hiltViewModel(),
) {
    // The top menu is shown when the app starts, with focus in it
    var drawerOpenOnStart by remember { mutableStateOf(true) }
    Box(
        modifier = modifier,
    ) {
        val backdropStyle = preferences.appPreferences.interfacePreferences.backdropStyle
        val settingsOpen = navigationManager.backStack.lastOrNull() is Destination.Settings
        // While the settings panel is open, the backdrop stays as it was when it opened, whatever
        // the page below does with it meanwhile
        val liveBackdrop by viewModel.backdropService.backdropFlow.collectAsStateWithLifecycle()
        val backdropBelowSettings = remember(settingsOpen) { liveBackdrop.takeIf { settingsOpen } }
        // Fully hidden under the search results' tint: the backdrop and page aren't drawn (they
        // stay as they are, and are drawn again the moment they show)
        var pageCovered by remember { mutableStateOf(false) }
        // The player covers the whole screen: the backdrop isn't drawn below it either, so its
        // full-screen layers aren't drawn again each time a subtitle changes
        val top = navigationManager.backStack.lastOrNull()
        val playerOpen = top is Destination.Playback || top is Destination.PlaybackList
        val skipWhenCovered =
            Modifier.drawWithContent { if (!pageCovered && !playerOpen) drawContent() }
        Backdrop(
            modifier = skipWhenCovered,
            backdrop = backdropBelowSettings ?: liveBackdrop,
            drawerIsOpen = false,
            backdropStyle = backdropStyle,
            enableTopScrim = enableTopScrim,
            prebakeColors = viewModel.backdropService::extractColorsFromBackdrop,
        )
        // While the top menu (search bar) is shown, the backdrop is dimmed along with the rest of the
        // UI; below the settings panel too, one dimming for both, so going from the menu to the
        // settings doesn't lighten it on the way
        var topMenuHasFocus by remember { mutableStateOf(false) }
        val topMenuDim by animateFloatAsState(
            targetValue =
                when {
                    settingsOpen -> SettingsDimAlpha
                    topMenuHasFocus -> TopMenuBackdropDim
                    else -> 0f
                },
            animationSpec = spring(stiffness = DrawerAnimationStiffness),
            label = "topMenuBackdropDim",
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(Color.Black.copy(alpha = topMenuDim)) },
        )
        // The top menu stays in place around the pages, so changing pages only animates the page.
        // Full screen pages hide it
        // The settings pages are a panel over the page they were opened from (see
        // OverlayPanelSceneStrategy), so the page below them counts as the current one
        val backStack = navigationManager.backStack
        // Below the settings panel the page is as dark as the dimmed backdrop under it (the
        // dimming above reaches the screen's edges, which the page doesn't), as under the search
        // panel (SearchPanel's ResultsDimAlpha)
        val belowSettingsDim by animateFloatAsState(
            targetValue = if (settingsOpen) SettingsDimAlpha else 0f,
            animationSpec = spring(stiffness = DrawerAnimationStiffness),
            label = "belowSettingsDim",
        )
        val current =
            backStack.lastOrNull { it !is Destination.Settings }
                ?: backStack.lastOrNull()
                ?: Destination.Home()
        // The movie page has a wider backdrop image than the carousels. Set from the destination,
        // so the image starts resizing as soon as the page changes, not when the old page is gone
        // The Discover movie page matches the movie page, so it gets the wider image too
        val wideBackdrop =
            (current as? Destination.MediaItem)?.type == BaseItemKind.MOVIE ||
                (current as? Destination.DiscoveredItem)?.item?.type == SeerrItemType.MOVIE
        LaunchedEffect(wideBackdrop) { FluidLayout.wideBackdrop = wideBackdrop }
        // The series page has a layout of its own in the backdrop recipe (see BackdropLayouts),
        // the Discover series page too
        val seriesBackdrop =
            (current as? Destination.MediaItem)?.type == BaseItemKind.SERIES ||
                (current as? Destination.DiscoveredItem)?.item?.type == SeerrItemType.TV
        LaunchedEffect(seriesBackdrop) { FluidLayout.seriesBackdrop = seriesBackdrop }
        // Opening a series or movie page swaps its backdrop in straight away, except from the carousels
        // (the home page and the libraries), where the usual crossfade stays
        val previous = backStack.getOrNull(backStack.indexOf(current) - 1)
        LaunchedEffect(current) {
            val fromCarousel =
                previous is Destination.Home ||
                    (
                        previous is Destination.MediaItem &&
                            (previous.type == BaseItemKind.COLLECTION_FOLDER || previous.type == BaseItemKind.USER_VIEW)
                    )
            val type =
                (current as? Destination.MediaItem)?.type
                    ?: (current as? Destination.DiscoveredItem)?.item?.type?.baseItemKind
            if ((type == BaseItemKind.SERIES || type == BaseItemKind.MOVIE) && !fromCarousel) {
                BackdropInstant.request()
            }
        }
        NavDrawer(
            destination = current,
            preferences = preferences,
            user = user,
            server = server,
            onClearBackdrop = viewModel::clearBackdrop,
            modifier = Modifier.fillMaxSize(),
            openOnStart = drawerOpenOnStart,
            onOpenedOnStart = { drawerOpenOnStart = false },
            hidden = current.fullScreen,
            settingsOpen = settingsOpen,
            onTopMenuFocusChange = { topMenuHasFocus = it },
            onPageCoveredChange = { pageCovered = it },
        ) { contentModifier ->
            NavDisplay(
                backStack = navigationManager.backStack,
                onBack = { navigationManager.goBack() },
                modifier = contentModifier,
                sceneStrategies = listOf(OverlayPanelSceneStrategy(), SinglePaneSceneStrategy()),
                entryDecorators =
                    listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                entryProvider = { key ->
                    key as Destination
                    val contentKey = "${key}_${server.id}_${user.id}"
                    val isSettings = key is Destination.Settings
                    NavEntry(
                        key,
                        contentKey = contentKey,
                        metadata = if (isSettings) overlayPanelMetadata else emptyMap(),
                    ) {
                        // Pages show their own tab rows: the top menu has no submenus
                        CompositionLocalProvider(
                            LocalDestination provides key,
                        ) {
                            if (isSettings) {
                                SettingsPanelScrim {
                                    DestinationContent(
                                        destination = key,
                                        preferences = preferences,
                                        onClearBackdrop = viewModel::clearBackdrop,
                                        // No page margins: the panel sits flush against the
                                        // screen's edge
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else {
                                DestinationContent(
                                    destination = key,
                                    preferences = preferences,
                                    onClearBackdrop = viewModel::clearBackdrop,
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .drawWithContent { if (!pageCovered) drawContent() }
                                            .padding(LocalPageMargins.current)
                                            .graphicsLayer { alpha = 1f - belowSettingsDim },
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}

/**
 * Around a settings panel: keeps focus in the panel (the page below is darkened, see belowSettingsDim)
 */
@Composable
private fun SettingsPanelScrim(content: @Composable () -> Unit) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .focusProperties {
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
        content()
    }
}

// How dark the backdrop gets while the top menu is shown
private const val TopMenuBackdropDim = .75f

// How dark the layer over the page and backdrop below the settings panel is (as under the search panel)
private const val SettingsDimAlpha = .74f
