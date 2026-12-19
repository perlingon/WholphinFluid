package com.github.damontecres.wholphin.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.services.BackdropService
import com.github.damontecres.wholphin.services.RememberedTabService
import com.github.damontecres.wholphin.services.UserPreferencesService
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.LocalTopMenuReveal
import com.github.damontecres.wholphin.ui.nav.rememberDrawerSubmenu
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.util.ResStringProvider
import com.github.damontecres.wholphin.ui.util.StringProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.util.SortedMap

@HiltViewModel(assistedFactory = TabViewModel.Factory::class)
class TabViewModel
    @AssistedInject
    constructor(
        val userPreferencesService: UserPreferencesService,
        private val rememberedTabService: RememberedTabService,
        private val backdropService: BackdropService,
        @param:Assisted private val itemId: String,
        @param:Assisted private val tabCount: Int,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(
                itemId: String,
                tabCount: Int,
            ): TabViewModel
        }

        private val _state = MutableStateFlow<Int>(UNSET)
        val state: StateFlow<Int> = _state

        val isShowClock =
            userPreferencesService.flow.map { it.appPreferences.interfacePreferences.showClock }

        init {
            viewModelScope.launchIO {
                val startingTab =
                    if (shouldRememberTabs()) {
                        Timber.v("Getting remembered tab for %s", itemId)
                        try {
                            rememberedTabService
                                .getRememberedTab(itemId)
                                ?.coerceIn(0..<tabCount)
                        } catch (ex: Exception) {
                            Timber.e(ex, "Error getting tab for %s", itemId)
                            null
                        } ?: 0
                    } else {
                        0
                    }
                _state.value = startingTab
            }
        }

        private suspend fun shouldRememberTabs(): Boolean =
            userPreferencesService
                .getCurrent()
                .appPreferences.interfacePreferences.rememberSelectedTab

        fun updateSelectedTabIndex(tabIndex: Int) {
            _state.value = tabIndex
            viewModelScope.launchIO {
                backdropService.clearBackdrop()
                if (shouldRememberTabs()) {
                    Timber.v("Saving remembered tab for %s: %s", itemId, tabIndex)
                    rememberedTabService.saveRememberedTab(itemId, tabIndex)
                }
            }
        }
    }

data class TabDetails(
    val title: StringProvider,
    val tabFocusRequester: FocusRequester = FocusRequester(),
    val contentFocusRequester: FocusRequester = FocusRequester(),
    val bringIntoViewRequester: BringIntoViewRequester = BringIntoViewRequester(),
) {
    constructor(
        @StringRes stringResId: Int,
    ) : this(ResStringProvider(stringResId))
}

const val UNSET = -1234

/**
 * A page showing multiple tabs
 *
 * This handles remembering the selected tabs via [TabViewModel] if needed
 */
@Composable
fun TabbedPage(
    itemId: String,
    tabs: List<TabDetails>,
    modifier: Modifier = Modifier,
    showTabs: Boolean = true,
    buttonTabs: Boolean = false,
    onDownFromTabs: ((selectedTabIndex: Int) -> Boolean)? = null,
    startTab: Int? = null,
    pageLabel: String? = null,
    onHome: (() -> Unit)? = null,
    viewModel: TabViewModel =
        hiltViewModel<TabViewModel, TabViewModel.Factory>(
            key = "$itemId-${tabs.size}",
            creationCallback = { it.create(itemId, tabs.size) },
        ),
    tabContent: @Composable (Int, TabDetails) -> Unit,
) {
    val selectedTabIndex by viewModel.state.collectAsState()
    // Opens at startTab rather than the remembered tab
    var startTabSet by remember { mutableStateOf(startTab == null) }
    LaunchedEffect(selectedTabIndex) {
        if (!startTabSet && selectedTabIndex != UNSET && startTab != null) {
            startTabSet = true
            if (selectedTabIndex != startTab) viewModel.updateSelectedTabIndex(startTab)
        }
    }
    val isShowClock by viewModel.isShowClock.collectAsState(true)
    TabbedPage(
        selectedTabIndex = selectedTabIndex,
        tabs = tabs,
        updateSelectedTabIndex = viewModel::updateSelectedTabIndex,
        isShowClock = isShowClock,
        modifier = modifier,
        showTabs = showTabs,
        buttonTabs = buttonTabs,
        onDownFromTabs = onDownFromTabs,
        pageLabel = pageLabel,
        onHome = onHome,
        tabContent = tabContent,
    )
}

/**
 * @param buttonTabs show the tabs as a row of buttons (see [NavButtonRow]) instead of a tab row
 * @param onDownFromTabs called on down from the row of buttons, with the selected tab; true when it
 * moved focus itself
 * @param onHome when given, a round Start (home) button before the page's label leads home
 */
@Composable
fun TabbedPage(
    selectedTabIndex: Int,
    tabs: List<TabDetails>,
    updateSelectedTabIndex: (Int) -> Unit,
    isShowClock: Boolean,
    modifier: Modifier = Modifier,
    showTabs: Boolean = true,
    buttonTabs: Boolean = false,
    onDownFromTabs: ((selectedTabIndex: Int) -> Boolean)? = null,
    pageLabel: String? = null,
    onHome: (() -> Unit)? = null,
    tabContent: @Composable (Int, TabDetails) -> Unit,
) {
    val currentSelectedTabIndex by rememberUpdatedState(selectedTabIndex)
    val currentOnDownFromTabs by rememberUpdatedState(onDownFromTabs)
    val endPadding =
        remember(isShowClock) {
            if (isShowClock) {
                184.dp
            } else {
                0.dp
            }
        }
    // Beside the nav drawer, the tabs are a submenu in the drawer instead of a row on the page
    val tabsInDrawer =
        rememberDrawerSubmenu(
            tabs = tabs,
            selectedIndex = selectedTabIndex,
            onSelect = updateSelectedTabIndex,
        )
    val topMenuReveal = LocalTopMenuReveal.current
    val density = LocalDensity.current
    // Height of the row of buttons, which is hidden while the top menu is shown
    var buttonRowHeight by remember { mutableIntStateOf(0) }
    val topMenuShown by remember { derivedStateOf { topMenuReveal() > 0.01f } }
    val buttonRowAlpha by animateFloatAsState(
        targetValue = if (topMenuShown) 0f else 1f,
        animationSpec = tween(ButtonRowFadeMillis),
        label = "buttonRowAlpha",
    )
    Column(
        modifier =
            modifier.graphicsLayer {
                // While the top menu is shown, the page moves up into the hidden row's place, so
                // the page's logo comes closer to the menu (keeping some room)
                if (buttonTabs && showTabs && !tabsInDrawer) {
                    val keep = with(density) { Spacing.lg.toPx() }
                    translationY = -topMenuReveal() * (buttonRowHeight - keep).coerceAtLeast(0f)
                }
            },
    ) {
        AnimatedVisibility(
            showTabs && !tabsInDrawer,
            enter = expandVertically(),
            exit = shrinkVertically(),
            modifier = Modifier.onSizeChanged { buttonRowHeight = it.height },
        ) {
            if (buttonTabs) {
                NavButtonRow(
                    selectedTabIndex = selectedTabIndex,
                    tabs = tabs,
                    onClick = updateSelectedTabIndex,
                    label = pageLabel,
                    onHome = onHome,
                    modifier =
                        Modifier
                            // Hidden while the top menu is shown, with a quick fade
                            .graphicsLayer { alpha = buttonRowAlpha }
                            .onPreviewKeyEvent { event ->
                                event.type == KeyEventType.KeyDown &&
                                    event.key == Key.DirectionDown &&
                                    currentOnDownFromTabs?.invoke(currentSelectedTabIndex) == true
                            }
                            // At the left, in line with the top menu's search button (the screen's
                            // left margin, less the page's own small indent)
                            .padding(
                                start = (FluidLayout.leftMargin() - Spacing.sm).coerceAtLeast(Spacing.lg),
                                top = Spacing.xl,
                                bottom = Spacing.md,
                                end = endPadding,
                            ),
                )
            } else {
                TabRow(
                    selectedTabIndex = selectedTabIndex,
                    modifier =
                        Modifier
                            .padding(top = Spacing.md, bottom = Spacing.md, end = endPadding),
                    tabs = tabs,
                    onClick = updateSelectedTabIndex,
                )
            }
        }
        selectedTabIndex.let { tabIndex ->
            if (tabIndex in tabs.indices) {
                tabContent.invoke(tabIndex, tabs[tabIndex])
            } else {
                DelayedLoadingPage(focusEnabled = false)
            }
        }
    }
}

@Composable
fun <T> KeyedTabbedPage(
    selectedTabKey: T,
    tabs: SortedMap<T, TabDetails>,
    updateSelectedTabKey: (T) -> Unit,
    isShowClock: Boolean,
    modifier: Modifier = Modifier,
    showTabs: Boolean = true,
    tabContent: @Composable (T, TabDetails) -> Unit,
) {
    val endPadding =
        remember(isShowClock) {
            if (isShowClock) {
                184.dp
            } else {
                0.dp
            }
        }
    val tabKeys = remember(tabs) { tabs.keys.toList() }
    val tabList = remember(tabs) { tabs.values.toList() }
    val currentUpdateSelectedTabKey by rememberUpdatedState(updateSelectedTabKey)
    val tabsInDrawer =
        rememberDrawerSubmenu(
            tabs = tabList,
            selectedIndex = tabKeys.indexOf(selectedTabKey),
            onSelect = { index -> tabKeys.getOrNull(index)?.let { currentUpdateSelectedTabKey(it) } },
        )
    Column(
        modifier = modifier,
    ) {
        AnimatedVisibility(
            showTabs && !tabsInDrawer,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            KeyedTabRow(
                selectedTabKey = selectedTabKey,
                modifier =
                    Modifier
                        .padding(top = Spacing.md, bottom = Spacing.md, end = endPadding),
                tabs = tabs,
                onClick = updateSelectedTabKey,
            )
        }
        AnimatedContent(
            targetState = selectedTabKey,
            transitionSpec = {
                (fadeIn(animationSpec = tween(300, delayMillis = 100)))
                    .togetherWith(fadeOut(animationSpec = tween(200)))
            },
        ) { tabKey ->
            val tab = tabs[tabKey]
            if (tab != null) {
                tabContent.invoke(tabKey, tab)
            } else {
                DelayedLoadingPage(focusEnabled = false)
            }
        }
    }
}

private const val ButtonRowFadeMillis = 90
