package com.github.damontecres.wholphin.ui.discover

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.TabDetails
import com.github.damontecres.wholphin.ui.components.TabbedPage
import com.github.damontecres.wholphin.ui.detail.FocusPageNavigationOnOpen
import com.github.damontecres.wholphin.ui.detail.rememberCarouselTabFocus
import com.github.damontecres.wholphin.ui.main.HomeFocusRequest
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.nav.DiscoverTabs
import com.github.damontecres.wholphin.ui.nav.NavDrawerItem
import com.github.damontecres.wholphin.ui.preferences.PreferencesViewModel
import com.github.damontecres.wholphin.util.DiscoverRequestType

@Composable
fun DiscoverPage(
    preferences: UserPreferences,
    modifier: Modifier = Modifier,
    preferencesViewModel: PreferencesViewModel = hiltViewModel(),
) {
    val tabs =
        remember { DiscoverTabs.map { TabDetails(it) } }
    var showHeader by rememberSaveable { mutableStateOf(true) }
    // Same page navigation as the movie and TV library pages
    val carouselFocus = rememberCarouselTabFocus()
    FocusPageNavigationOnOpen(carouselFocus, tabs[0]) { showHeader = true }

    TabbedPage(
        itemId = NavDrawerItem.Discover.id,
        tabs = tabs,
        modifier = modifier,
        showTabs = showHeader,
        buttonTabs = true,
        onDownFromTabs = { selected -> selected == 0 && carouselFocus.focusFirstCarousel() },
        // Opened from the top menu: the first tab, with focus on its button
        startTab = if (carouselFocus.takeFocus) null else 0,
        pageLabel = stringResource(R.string.discover),
        onHome = {
            HomeFocusRequest.navigation = true
            preferencesViewModel.navigationManager.goToHome()
        },
    ) { tabIndex, tabDetails ->
        when (tabIndex) {
            // Discover rows
            0 -> {
                SeerrDiscoverPage(
                    preferences = preferences,
                    positionCallback = { pos ->
                        // The first row of cards counts as row 0 for up to the page navigation
                        carouselFocus.row = pos.row
                        // The page navigation scrolls away while the rows have focus
                        showHeader = false
                    },
                    takeFocus = carouselFocus.takeFocus,
                    focusFirstItem = carouselFocus.focusFirstItem,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { event ->
                                carouselFocus.onCarouselKey(event, tabDetails) { showHeader = true }
                            }.focusRequester(tabDetails.contentFocusRequester),
                )
            }

            // Requests
            1 -> {
                SeerrRequestsPage(
                    focusRequesterOnEmpty = tabDetails.tabFocusRequester,
                    positionCallback = { columns, index -> showHeader = index < columns },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .focusRequester(tabDetails.contentFocusRequester),
                )
            }

            // Search
            2 -> {
                DiscoverSearchPage(
                    preferences = preferences,
                    positionCallback = { columns, index -> showHeader = index < columns },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .focusRequester(tabDetails.contentFocusRequester),
                )
            }

            // Movies
            3 -> {
                DiscoverRequestGrid(
                    viewModelKey = "movies",
                    showTitle = false,
                    destination =
                        Destination.DiscoverMoreResult(
                            DiscoverRequestType.DISCOVER_MOVIES,
                            0,
                        ),
                    positionCallback = { columns, index -> showHeader = index < columns },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .focusRequester(tabDetails.contentFocusRequester),
                )
            }

            // TV
            4 -> {
                DiscoverRequestGrid(
                    viewModelKey = "tv",
                    showTitle = false,
                    destination =
                        Destination.DiscoverMoreResult(
                            DiscoverRequestType.DISCOVER_TV,
                            0,
                        ),
                    positionCallback = { columns, index -> showHeader = index < columns },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .focusRequester(tabDetails.contentFocusRequester),
                )
            }

            else -> {
                ErrorMessage("Invalid tab index $tabIndex", null)
            }
        }
    }
}
