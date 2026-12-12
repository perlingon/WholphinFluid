package com.github.damontecres.wholphin.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.CoStarGroup
import com.github.damontecres.wholphin.data.model.ConnectionFilm
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.PersonConnections
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.CollectionTreeService
import com.github.damontecres.wholphin.services.FavoriteWatchManager
import com.github.damontecres.wholphin.services.ImageUrlService
import com.github.damontecres.wholphin.services.MediaInsightsService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.SeerrService
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.ItemRowFields
import com.github.damontecres.wholphin.ui.PreviewTvSpec
import com.github.damontecres.wholphin.ui.cards.ItemRowTitle
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.LoadingPage
import com.github.damontecres.wholphin.ui.components.LoadingRow
import com.github.damontecres.wholphin.ui.components.OverviewText
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialog
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialogInfo
import com.github.damontecres.wholphin.ui.data.RowColumn
import com.github.damontecres.wholphin.ui.detail.series.SectionTabStrip
import com.github.damontecres.wholphin.ui.discover.DiscoverRow
import com.github.damontecres.wholphin.ui.discover.DiscoverRowData
import com.github.damontecres.wholphin.ui.formatDate
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.rememberPosition
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.WholphinTheme
import com.github.damontecres.wholphin.ui.toBaseItems
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.ResStringProvider
import com.github.damontecres.wholphin.util.ApiRequestPager
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.DiscoverRequestType
import com.github.damontecres.wholphin.util.GetItemsRequestHandler
import com.github.damontecres.wholphin.util.RowLoadingState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.time.LocalDate
import java.util.UUID

@HiltViewModel(assistedFactory = PersonViewModel.Factory::class)
class PersonViewModel
    @AssistedInject
    constructor(
        private val api: ApiClient,
        val navigationManager: NavigationManager,
        private val favoriteWatchManager: FavoriteWatchManager,
        private val seerrService: SeerrService,
        private val mediaInsightsService: MediaInsightsService,
        private val collectionTreeService: CollectionTreeService,
        private val imageUrlService: ImageUrlService,
        @Assisted val itemId: UUID,
    ) : ViewModel() {
        @AssistedFactory
        interface Factory {
            fun create(itemId: UUID): PersonViewModel
        }

        private val _state = MutableStateFlow(PersonState())
        val state: StateFlow<PersonState> = _state

        // Films asked for by loadFilms, so each is fetched once
        private val requested =
            java.util.concurrent.ConcurrentHashMap
                .newKeySet<UUID>()

        private suspend fun updatePerson(): BaseItem {
            val person =
                api.libraryApi
                    .getItem(itemId)
                    .content
                    .let { BaseItem(it) }
            _state.update {
                it.copy(
                    person = DataLoadingState.Success(person),
                )
            }
            return person
        }

        init {
            viewModelScope.launchIO {
                try {
                    val person = updatePerson()
                    // Always asked for: Jellyfin's counts on the person can be missing or leave out
                    // guest appearances, and the tabs are shown from what the rows hold
                    fetchRow(person.id, BaseItemKind.MOVIE) { state, row -> state.copy(movies = row) }
                    fetchRow(person.id, BaseItemKind.SERIES) { state, row -> state.copy(series = row) }
                    fetchRow(person.id, BaseItemKind.EPISODE) { state, row -> state.copy(episodes = row) }
                    viewModelScope.launchIO { fetchConnections() }
                    viewModelScope.launchIO {
                        val results = seerrService.similar(person).orEmpty()
                        _state.update {
                            it.copy(
                                discovered = results,
                                discoverPerson = seerrService.discoverPerson(person),
                            )
                        }
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching person %s", itemId)
                    _state.update { it.copy(person = DataLoadingState.Error(ex)) }
                }
            }
        }

        private fun fetchRow(
            itemId: UUID,
            type: BaseItemKind,
            update: (PersonState, RowLoadingState) -> PersonState,
        ) {
            viewModelScope.launchIO {
                _state.update {
                    update.invoke(it, RowLoadingState.Loading)
                }
                try {
                    val request =
                        GetItemsRequest(
                            personIds = listOf(itemId),
                            includeItemTypes = listOf(type),
                            fields = ItemRowFields,
                            recursive = true,
                            sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME),
                            sortOrder = listOf(SortOrder.DESCENDING, SortOrder.DESCENDING, SortOrder.ASCENDING),
                        )
                    val pager =
                        ApiRequestPager(
                            api,
                            request,
                            GetItemsRequestHandler,
                            viewModelScope,
                            pageSize = 15,
                            useSeriesForPrimary = false,
                        ).init()
                    _state.update {
                        update.invoke(it, RowLoadingState.Success(pager))
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching $type for $itemId")
                    _state.update {
                        update.invoke(it, RowLoadingState.Error(ex))
                    }
                }
            }
        }

        /**
         * Library connections from Media Insights, then the posters of the reunion films and the
         * pictures of the collections. Without the plugin nothing is set and the rows stay hidden
         */
        private suspend fun fetchConnections() {
            val connections =
                try {
                    mediaInsightsService.personConnections(itemId)
                } catch (ex: Exception) {
                    Timber.w(ex, "Error fetching library connections for %s", itemId)
                    null
                } ?: return
            val shown =
                connections.copy(
                    // Older plugins also list people with a single film together
                    directedBy = connections.directedBy.filter { it.filmsTogether >= 2 && it.itemIds.isNotEmpty() },
                    frequentCoStars = connections.frequentCoStars.filter { it.filmsTogether >= 2 && it.itemIds.isNotEmpty() },
                    reunions = connections.reunions.filter { it.recurringCoStars.isNotEmpty() && it.uuid != null }.take(MAX_REUNIONS),
                    themes = connections.themes.filter { it.uuid != null && it.itemIds.isNotEmpty() },
                    // The co-stars row: the plugin's groups when it has them (co-stars with
                    // exactly the same films in one card), otherwise one card per co-star
                    coStarGroups =
                        (
                            connections.coStarGroups
                                ?: connections.frequentCoStars.map {
                                    CoStarGroup(members = listOf(it), filmsTogether = it.filmsTogether, items = it.items)
                                }
                        ).filter { it.filmsTogether >= 2 && it.members.isNotEmpty() && it.itemIds.isNotEmpty() },
                )
            _state.update { it.copy(connections = shown) }
            loadFilms(shown.reunions.mapNotNull { it.uuid })
            val images =
                shown.themes.associate { theme ->
                    theme.id to
                        try {
                            themeImageUrl(theme.uuid!!, theme.itemIds.first())
                        } catch (ex: Exception) {
                            Timber.w(ex, "No picture for collection %s", theme.id)
                            null
                        }
                }
            _state.update { it.copy(themeImages = images) }
        }

        /** The collection's picture as on the Collections page, else a backdrop of its first film */
        private suspend fun themeImageUrl(
            collectionId: UUID,
            firstFilm: UUID,
        ): String? {
            val backdrop = collectionTreeService.entry(collectionId)?.backdropItem
            return if (backdrop != null) {
                imageUrlService.getItemImageUrl(
                    itemId = backdrop.id,
                    itemType = backdrop.type,
                    seriesId = null,
                    useSeriesForPrimary = true,
                    imageType = ImageType.BACKDROP,
                    imageTags = backdrop.imageTags.orEmpty(),
                    fillWidth = THEME_IMAGE_WIDTH,
                    backdropTags = backdrop.backdropImageTags.orEmpty(),
                )
            } else {
                imageUrlService.getItemImageUrl(
                    itemId = firstFilm,
                    imageType = ImageType.BACKDROP,
                    fillWidth = THEME_IMAGE_WIDTH,
                )
            }
        }

        /** Fetches the films among [ids] that aren't loaded yet, for the carousels and reunions */
        fun loadFilms(ids: List<UUID>) {
            val missing = ids.filter { it !in _state.value.connectionItems && it !in requested }
            if (missing.isEmpty()) return
            requested.addAll(missing)
            viewModelScope.launchIO {
                try {
                    val items =
                        missing.chunked(50).flatMap { chunk ->
                            GetItemsRequestHandler
                                .execute(api, GetItemsRequest(ids = chunk, fields = ItemRowFields))
                                .toBaseItems(api, false)
                        }
                    _state.update { st -> st.copy(connectionItems = st.connectionItems + items.associateBy { it.id }) }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching films for library connections")
                    requested.removeAll(missing.toSet())
                }
            }
        }

        fun setFavorite(favorite: Boolean) {
            viewModelScope.launchIO {
                favoriteWatchManager.trySetFavorite(itemId, favorite)
                updatePerson()
            }
        }
    }

private const val MAX_REUNIONS = 30
private const val THEME_IMAGE_WIDTH = 480

data class PersonState(
    val person: DataLoadingState<BaseItem> = DataLoadingState.Pending,
    // From Media Insights; null without the plugin
    val connections: PersonConnections? = null,
    // Films loaded for the connection rows, by id
    val connectionItems: Map<UUID, BaseItem> = emptyMap(),
    // Collection id -> picture for the collection cards
    val themeImages: Map<String, String?> = emptyMap(),
    val movies: RowLoadingState = RowLoadingState.Pending,
    val series: RowLoadingState = RowLoadingState.Pending,
    val episodes: RowLoadingState = RowLoadingState.Pending,
    val discovered: List<DiscoverItem> = emptyList(),
    val discoverPerson: DiscoverItem? = null,
)

@Composable
fun PersonPage(
    preferences: UserPreferences,
    destination: Destination.MediaItem,
    modifier: Modifier = Modifier,
    viewModel: PersonViewModel =
        hiltViewModel<PersonViewModel, PersonViewModel.Factory>(
            creationCallback = { it.create(destination.itemId) },
        ),
) {
    val state by viewModel.state.collectAsState()
    when (val st = state.person) {
        is DataLoadingState.Error -> {
            ErrorMessage(st, modifier)
        }

        DataLoadingState.Loading,
        DataLoadingState.Pending,
        -> {
            LoadingPage(modifier)
        }

        is DataLoadingState.Success<BaseItem> -> {
            val person = st.data
            var showOverviewDialog by remember { mutableStateOf(false) }
            val name = remember(person) { person.name ?: person.id.toString() }
            val imageUrl = rememberPersonImageUrl(person.id, PHOTO_HEIGHT)
            // A long filmography is hard to navigate as a row, so it is cut at the same
            // limit as the home page rows and the rest is left to the full grid
            val maxItems = preferences.appPreferences.homePagePreferences.maxItemsPerRow
            val discovered =
                remember(state.discovered, maxItems) { state.discovered.take(maxItems) }

            PersonPageContent(
                name = name,
                overview = person.data.overview,
                imageUrl = imageUrl,
                birthdate = person.data.premiereDate?.toLocalDate(),
                deathdate = person.data.endDate?.toLocalDate(),
                birthPlace = person.data.productionLocations?.firstOrNull(),
                favorite = person.favorite,
                movieCount = person.data.movieCount ?: 0,
                seriesCount = person.data.seriesCount ?: 0,
                episodeCount = person.data.episodeCount ?: 0,
                movies = state.movies,
                series = state.series,
                episodes = state.episodes,
                connections = state.connections,
                connectionItems = state.connectionItems,
                themeImages = state.themeImages,
                loadFilms = viewModel::loadFilms,
                onClickItem = { _, item ->
                    viewModel.navigationManager.navigateTo(item.destination())
                },
                onOpen = { viewModel.navigationManager.navigateTo(it) },
                overviewOnClick = { showOverviewDialog = true },
                favoriteOnClick = {
                    viewModel.setFavorite(!person.favorite)
                },
                discovered = discovered,
                onClickDiscover = { _, item ->
                    viewModel.navigationManager.navigateTo(item.destination)
                },
                onClickViewMoreDiscover = {
                    state.discoverPerson?.let {
                        viewModel.navigationManager.navigateTo(
                            Destination.DiscoveredItem(it, maxItems),
                        )
                    }
                },
                enableViewMoreDiscover = state.discovered.size > discovered.size,
                modifier = modifier,
            )
            AnimatedVisibility(showOverviewDialog) {
                ItemDetailsDialog(
                    info =
                        ItemDetailsDialogInfo(
                            title = name,
                            overview = person.data.overview,
                            genres = listOf(),
                            files = listOf(),
                        ),
                    showFilePath = false,
                    onDismissRequest = { showOverviewDialog = false },
                )
            }
        }
    }
}

// Rows, for putting focus back where it was when coming back to the page
private const val HEADER_ROW = 0
private const val MOVIE_ROW = 1
private const val SERIES_ROW = 2
private const val EPISODE_ROW = 3
private const val DISCOVER_ROW = EPISODE_ROW + 1
private const val DIRECTED_ROW = 10
private const val THEMES_ROW = 11
private const val REUNIONS_ROW = 12
private const val COSTARS_ROW = 13
private const val DIRECTED_CARDS_ROW = 20
private const val THEMES_CARDS_ROW = 21
private const val COSTARS_CARDS_ROW = 23

private val PHOTO_HEIGHT = 180.dp

private enum class PersonTab { MOVIES, SHOWS }

@Composable
fun PersonPageContent(
    name: String,
    overview: String?,
    imageUrl: String?,
    birthdate: LocalDate?,
    deathdate: LocalDate?,
    birthPlace: String?,
    favorite: Boolean,
    movieCount: Int,
    seriesCount: Int,
    episodeCount: Int,
    movies: RowLoadingState,
    series: RowLoadingState,
    episodes: RowLoadingState,
    connections: PersonConnections?,
    connectionItems: Map<UUID, BaseItem>,
    themeImages: Map<String, String?>,
    loadFilms: (List<UUID>) -> Unit,
    discovered: List<DiscoverItem>,
    onClickItem: (Int, BaseItem) -> Unit,
    onOpen: (Destination) -> Unit,
    overviewOnClick: () -> Unit,
    favoriteOnClick: () -> Unit,
    onClickDiscover: (Int, DiscoverItem) -> Unit,
    onClickViewMoreDiscover: () -> Unit,
    enableViewMoreDiscover: Boolean,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val headerFocusRequester = remember { FocusRequester() }
    var position by rememberPosition()

    // "Movies (12)" and "TV shows (3)"; a tab without anything in it isn't shown. The counts are
    // the loaded rows' once there, Jellyfin's until then
    val movieTotal = (movies as? RowLoadingState.Success)?.items?.size ?: movieCount
    val seriesTotal = (series as? RowLoadingState.Success)?.items?.size ?: seriesCount
    val episodeTotal = (episodes as? RowLoadingState.Success)?.items?.size ?: episodeCount
    val tabs =
        buildList {
            if (movieTotal > 0) add(PersonTab.MOVIES)
            if (seriesTotal > 0 || episodeTotal > 0) add(PersonTab.SHOWS)
        }
    val tabLabels =
        tabs.map {
            when (it) {
                PersonTab.MOVIES -> {
                    stringResource(R.string.person_tab_movies, movieTotal)
                }

                PersonTab.SHOWS -> {
                    // Only guest appearances: "Episodes (1)"
                    if (seriesTotal > 0) {
                        stringResource(R.string.person_tab_shows, seriesTotal)
                    } else {
                        stringResource(R.string.person_tab_episodes, episodeTotal)
                    }
                }
            }
        }
    var selectedTabName by rememberSaveable { mutableStateOf(PersonTab.MOVIES.name) }
    val selectedTab = tabs.firstOrNull { it.name == selectedTabName } ?: tabs.firstOrNull()
    val tabRequesters = remember(tabs.size) { List(tabs.size) { FocusRequester() } }

    // The card opened in each connection row (none at first), kept when coming back to the page
    var openDirector by rememberSaveable { mutableStateOf<String?>(null) }
    var openTheme by rememberSaveable { mutableStateOf<String?>(null) }
    var openCoStar by rememberSaveable { mutableStateOf<String?>(null) }
    // A group of co-stars whose members are shown in a dialog, to pick one to open
    var openGroup by remember { mutableStateOf<CoStarGroup?>(null) }
    openGroup?.let { group ->
        CoStarGroupDialog(
            group = group,
            onClickMember = { member ->
                openGroup = null
                member.uuid?.let { onOpen(Destination.MediaItem(it, BaseItemKind.PERSON)) }
            },
            onDismissRequest = { openGroup = null },
        )
    }

    LaunchedEffect(Unit) {
        when {
            position.row > HEADER_ROW -> focusRequester.tryRequestFocus()
            selectedTab != null -> tabRequesters.getOrNull(tabs.indexOf(selectedTab))?.tryRequestFocus()
            else -> headerFocusRequester.tryRequestFocus()
        }
    }
    var focusedOnHeader by remember { mutableStateOf(false) }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(Spacing.block),
        userScrollEnabled = !focusedOnHeader,
        modifier = modifier,
    ) {
        item {
            PersonHeader(
                name = name,
                overview = overview,
                imageUrl = imageUrl,
                birthdate = birthdate,
                birthPlace = birthPlace,
                deathdate = deathdate,
                favorite = favorite,
                overviewOnClick = overviewOnClick,
                favoriteOnClick = favoriteOnClick,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.md)
                        .focusRequester(headerFocusRequester)
                        .onFocusChanged {
                            focusedOnHeader = it.hasFocus
                        },
            )
        }
        if (tabs.isNotEmpty()) {
            item {
                SectionTabStrip(
                    labels = tabLabels,
                    selected = tabs.indexOf(selectedTab),
                    onSelect = { selectedTabName = tabs[it].name },
                    tabRequesters = tabRequesters,
                    modifier =
                        Modifier
                            .padding(start = (FluidLayout.headlineInset() - Spacing.lg).coerceAtLeast(0.dp))
                            .height(61.dp),
                )
            }
        }
        if (selectedTab == PersonTab.MOVIES) {
            item {
                LoadingRow(
                    title = stringResource(R.string.movies_title),
                    state = movies,
                    rowIndex = MOVIE_ROW,
                    position = position,
                    focusRequester = focusRequester,
                    onClickItem = onClickItem,
                    onClickPosition = { position = it },
                    showIfEmpty = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            connections?.let { c ->
                if (c.directedBy.isNotEmpty()) {
                    item {
                        val films = c.directedBy.firstOrNull { (it.id ?: it.name) == openDirector }?.itemIds
                        LaunchedEffect(films) {
                            // Focus moving quickly along the row doesn't load every card's films
                            delay(300)
                            films?.let(loadFilms)
                        }
                        ConnectionTabRow(
                            title = stringResource(R.string.person_directed_by),
                            entries = c.directedBy,
                            key = { it.id ?: it.name },
                            filmCount = { it.itemIds.size },
                            selectedKey = openDirector,
                            onSelect = { openDirector = it },
                            films = films?.let { ids -> ids.mapNotNull { connectionItems[it] }.takeIf { it.size == ids.size } },
                            onClickFilm = { index, item ->
                                position = RowColumn(DIRECTED_ROW, index)
                                onClickItem(index, item)
                            },
                            carouselFocusIndex = position.column.takeIf { position.row == DIRECTED_ROW },
                            focusRequester = focusRequester,
                            modifier = Modifier.fillMaxWidth(),
                            cardFocusIndex = position.column.takeIf { position.row == DIRECTED_CARDS_ROW },
                        ) { index, director, mod ->
                            DirectorPill(
                                director = director,
                                selected = (director.id ?: director.name) == openDirector,
                                onClick = {
                                    director.uuid?.let {
                                        position = RowColumn(DIRECTED_CARDS_ROW, index)
                                        onOpen(Destination.MediaItem(it, BaseItemKind.PERSON))
                                    }
                                },
                                onLongClick = {},
                                modifier = mod,
                            )
                        }
                    }
                }
                if (c.themes.isNotEmpty()) {
                    item {
                        val films = c.themes.firstOrNull { it.id == openTheme }?.itemIds
                        LaunchedEffect(films) {
                            // Focus moving quickly along the row doesn't load every card's films
                            delay(300)
                            films?.let(loadFilms)
                        }
                        ConnectionTabRow(
                            title = stringResource(R.string.person_themes, firstName(name)),
                            entries = c.themes,
                            key = { it.id },
                            filmCount = { it.itemIds.size },
                            selectedKey = openTheme,
                            onSelect = { openTheme = it },
                            films = films?.let { ids -> ids.mapNotNull { connectionItems[it] }.takeIf { it.size == ids.size } },
                            onClickFilm = { index, item ->
                                position = RowColumn(THEMES_ROW, index)
                                onClickItem(index, item)
                            },
                            carouselFocusIndex = position.column.takeIf { position.row == THEMES_ROW },
                            focusRequester = focusRequester,
                            modifier = Modifier.fillMaxWidth(),
                            cardFocusIndex = position.column.takeIf { position.row == THEMES_CARDS_ROW },
                        ) { index, theme, mod ->
                            ThemeCard(
                                theme = theme,
                                imageUrl = themeImages[theme.id],
                                onClick = {
                                    theme.uuid?.let {
                                        position = RowColumn(THEMES_CARDS_ROW, index)
                                        onOpen(Destination.MediaItem(it, BaseItemKind.BOX_SET))
                                    }
                                },
                                onLongClick = {},
                                modifier = mod,
                            )
                        }
                    }
                }
                if (c.reunions.isNotEmpty()) {
                    item {
                        ReunionsRow(
                            reunions = c.reunions,
                            items = connectionItems,
                            focusIndex = position.column.takeIf { position.row == REUNIONS_ROW },
                            focusRequester = focusRequester,
                            onClick = { index, item ->
                                position = RowColumn(REUNIONS_ROW, index)
                                onClickItem(index, item)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                val coStars = c.coStarGroups.orEmpty()
                if (coStars.isNotEmpty()) {
                    item {
                        val films = coStars.firstOrNull { it.key == openCoStar }?.itemIds
                        LaunchedEffect(films) {
                            // Focus moving quickly along the row doesn't load every card's films
                            delay(300)
                            films?.let(loadFilms)
                        }
                        ConnectionTabRow(
                            title = stringResource(R.string.person_frequent_costars),
                            entries = coStars,
                            key = { it.key },
                            filmCount = { it.itemIds.size },
                            selectedKey = openCoStar,
                            onSelect = { openCoStar = it },
                            films = films?.let { ids -> ids.mapNotNull { connectionItems[it] }.takeIf { it.size == ids.size } },
                            onClickFilm = { index, item ->
                                position = RowColumn(COSTARS_ROW, index)
                                onClickItem(index, item)
                            },
                            carouselFocusIndex = position.column.takeIf { position.row == COSTARS_ROW },
                            focusRequester = focusRequester,
                            modifier = Modifier.fillMaxWidth(),
                            cardFocusIndex = position.column.takeIf { position.row == COSTARS_CARDS_ROW },
                        ) { index, group, mod ->
                            val single = group.members.singleOrNull()
                            if (single != null) {
                                CoStarCard(
                                    coStar = single,
                                    filmsTogether = group.filmsTogether,
                                    onClick = {
                                        single.uuid?.let {
                                            position = RowColumn(COSTARS_CARDS_ROW, index)
                                            onOpen(Destination.MediaItem(it, BaseItemKind.PERSON))
                                        }
                                    },
                                    onLongClick = {},
                                    modifier = mod,
                                )
                            } else {
                                CoStarGroupCard(
                                    group = group,
                                    onClick = {
                                        position = RowColumn(COSTARS_CARDS_ROW, index)
                                        openGroup = group
                                    },
                                    modifier = mod,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (selectedTab == PersonTab.SHOWS) {
            item {
                LoadingRow(
                    title = stringResource(R.string.tv_shows_title),
                    state = series,
                    rowIndex = SERIES_ROW,
                    position = position,
                    focusRequester = focusRequester,
                    onClickItem = onClickItem,
                    onClickPosition = { position = it },
                    showIfEmpty = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                LoadingRow(
                    title = stringResource(R.string.episodes),
                    state = episodes,
                    rowIndex = EPISODE_ROW,
                    position = position,
                    focusRequester = focusRequester,
                    onClickItem = onClickItem,
                    onClickPosition = { position = it },
                    showIfEmpty = false,
                    horizontalPadding = 24.dp,
                    modifier = Modifier.fillMaxWidth(),
                    cardContent = { index, item, mod, onClick, onLongClick ->
                        SeasonCard(
                            item = item,
                            onClick = {
                                position = RowColumn(EPISODE_ROW, index)
                                onClick.invoke()
                            },
                            onLongClick = onLongClick,
                            imageHeight = Cards.heightEpisode,
                            aspectRatio = item?.aspectRatio ?: AspectRatios.FOUR_THREE,
                            modifier =
                                mod
                                    .ifElse(
                                        position.row == EPISODE_ROW && position.column == index,
                                        Modifier.focusRequester(focusRequester),
                                    ),
                        )
                    },
                )
            }
        }
        if (discovered.isNotEmpty()) {
            item {
                DiscoverRow(
                    row =
                        DiscoverRowData(
                            ResStringProvider(R.string.discover),
                            DataLoadingState.Success(discovered),
                            DiscoverRequestType.UNKNOWN,
                        ),
                    onClickItem = { index: Int, item: DiscoverItem ->
                        position = RowColumn(DISCOVER_ROW, index)
                        onClickDiscover.invoke(index, item)
                    },
                    onLongClickItem = { _, _ -> },
                    onCardFocus = {},
                    focusRequester = focusRequester,
                    enableViewMore = enableViewMoreDiscover,
                    onClickViewMore = {
                        position = RowColumn(DISCOVER_ROW, discovered.size)
                        onClickViewMoreDiscover.invoke()
                    },
                )
            }
        }
        item { Spacer(Modifier.height(Spacing.section)) }
    }
}

/** The first word of a name, for headings like "Anna keeps returning in" */
private fun firstName(name: String): String = name.trim().substringBefore(' ').ifBlank { name }

/** The person's films sorted by how many familiar faces are in them; opens the film */
@Composable
private fun ReunionsRow(
    reunions: List<ConnectionFilm>,
    items: Map<UUID, BaseItem>,
    focusIndex: Int?,
    focusRequester: FocusRequester,
    onClick: (Int, BaseItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstFocus = remember { FocusRequester() }
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.item),
        modifier = modifier,
    ) {
        ItemRowTitle(stringResource(R.string.person_reunions))
        LazyRow(
            state = rememberLazyListState(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.card),
            contentPadding =
                PaddingValues(
                    start = FluidLayout.rowStart(Spacing.card),
                    end = Spacing.card,
                    top = Spacing.sm,
                    bottom = Spacing.sm,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRestorer(firstFocus),
        ) {
            itemsIndexed(reunions, key = { _, it -> it.id }) { index, film ->
                val item = film.uuid?.let { items[it] }
                ReunionCard(
                    film = film,
                    item = item,
                    onClick = { item?.let { onClick(index, it) } },
                    modifier =
                        Modifier
                            .ifElse(index == 0, Modifier.focusRequester(firstFocus))
                            .ifElse(index == focusIndex, Modifier.focusRequester(focusRequester)),
                )
            }
        }
    }
}

fun rowTitle(
    prefix: String,
    state: RowLoadingState,
): String =
    if (state is RowLoadingState.Success) {
        "$prefix (${state.items.size})"
    } else {
        prefix
    }

/**
 * The top of a person page: the name, then the photo (with the favourite button at its corner),
 * birth and death, and the biography
 */
@Composable
fun PersonHeader(
    name: String,
    overview: String?,
    imageUrl: String?,
    birthdate: LocalDate?,
    deathdate: LocalDate?,
    birthPlace: String?,
    favorite: Boolean,
    overviewOnClick: () -> Unit,
    favoriteOnClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val textColor = MaterialTheme.colorScheme.onSurface
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        modifier =
            modifier
                .bringIntoViewRequester(bringIntoViewRequester)
                .padding(start = FluidLayout.headlineInset(), end = Spacing.xxl),
    ) {
        Text(
            text = name,
            color = textColor,
            style = MaterialTheme.typography.displaySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            val interactionSource = remember { MutableInteractionSource() }
            val buttonInteractionSource = remember { MutableInteractionSource() }
            val focused =
                interactionSource.collectIsFocusedAsState().value ||
                    buttonInteractionSource.collectIsFocusedAsState().value
            LaunchedEffect(focused) {
                if (focused) {
                    bringIntoViewRequester.bringIntoView()
                }
            }
            // The photo, with the heart over its bottom right corner
            Box(modifier = Modifier.size(width = PHOTO_HEIGHT * AspectRatios.TALL + Spacing.sm, height = PHOTO_HEIGHT + Spacing.sm)) {
                PersonPhoto(
                    imageUrl = imageUrl,
                    name = name,
                    shape = RoundedCornerShape(Spacing.sm),
                    fontSize = 44.sp,
                    modifier = Modifier.size(width = PHOTO_HEIGHT * AspectRatios.TALL, height = PHOTO_HEIGHT),
                )
                FavoriteBubble(
                    favorite = favorite,
                    onClick = favoriteOnClick,
                    interactionSource = buttonInteractionSource,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                modifier = Modifier.width(184.dp),
            ) {
                birthdate?.let {
                    val age = if (deathdate == null) birthdate.until(LocalDate.now())?.years else null
                    val text =
                        if (age != null) {
                            stringResource(R.string.born) + ": ${formatDate(it)} (${
                                pluralStringResource(R.plurals.years_old, age, age)
                            })"
                        } else {
                            stringResource(R.string.born) + ": ${formatDate(it)}"
                        }
                    Text(text = text, color = textColor, style = MaterialTheme.typography.bodyMedium)
                }
                deathdate?.let {
                    val age = birthdate?.until(it)?.years
                    val text =
                        if (age != null) {
                            stringResource(R.string.died) + ": ${formatDate(it)} (${
                                pluralStringResource(R.plurals.years_old, age, age)
                            })"
                        } else {
                            stringResource(R.string.died) + ": ${formatDate(it)}"
                        }
                    Text(text = text, color = textColor, style = MaterialTheme.typography.bodyMedium)
                }
                if (birthPlace.isNotNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.birthplace) + ": $birthPlace",
                        color = textColor,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (overview.isNotNullOrBlank()) {
                OverviewText(
                    overview = overview,
                    maxLines = 6,
                    onClick = overviewOnClick,
                    interactionSource = interactionSource,
                    modifier = Modifier.weight(1f).widthIn(max = 560.dp),
                )
            }
        }
    }
}

@PreviewTvSpec
@Composable
private fun PersonPreview() {
    WholphinTheme {
        PersonHeader(
            name = "John Smith",
            overview = "John Smith is an actor",
            imageUrl = null,
            birthdate = LocalDate.of(1975, 3, 22),
            birthPlace = "Phoenix, Arizona, USA",
            deathdate = LocalDate.of(2025, 2, 1),
            overviewOnClick = {},
            favorite = true,
            favoriteOnClick = {},
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
