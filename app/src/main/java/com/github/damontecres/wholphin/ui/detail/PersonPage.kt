package com.github.damontecres.wholphin.ui.detail

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.core.DataStore
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.CoStarGroup
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.PersonConnections
import com.github.damontecres.wholphin.data.model.SeerrAvailability
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.preferences.PersonConnectionsSource
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.CollectionTreeService
import com.github.damontecres.wholphin.services.FavoriteWatchManager
import com.github.damontecres.wholphin.services.ImageUrlService
import com.github.damontecres.wholphin.services.MediaInsightsService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.PersonDiscoverGroup
import com.github.damontecres.wholphin.services.SeerrConnections
import com.github.damontecres.wholphin.services.SeerrConnectionsService
import com.github.damontecres.wholphin.services.SeerrService
import com.github.damontecres.wholphin.services.tmdbId
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.ItemRowFields
import com.github.damontecres.wholphin.ui.PreviewTvSpec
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
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.rememberPosition
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.WholphinTheme
import com.github.damontecres.wholphin.ui.toBaseItems
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.ResArgStringProvider
import com.github.damontecres.wholphin.util.ApiRequestPager
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.DiscoverRequestType
import com.github.damontecres.wholphin.util.GetItemsRequestHandler
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.personApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.PersonKind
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
        private val seerrConnectionsService: SeerrConnectionsService,
        private val preferences: DataStore<AppPreferences>,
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
                    viewModelScope.launchIO { fetchEpisodeGroups(person.id) }
                    viewModelScope.launchIO { fetchConnections(person) }
                    viewModelScope.launchIO {
                        val groups = seerrService.personDiscoverGroups(person).orEmpty()
                        _state.update {
                            it.copy(
                                discoverGroups = groups,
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
            update: (PersonState, DataLoadingState<List<BaseItem?>>) -> PersonState,
        ) {
            viewModelScope.launchIO {
                _state.update {
                    update.invoke(it, DataLoadingState.Loading)
                }
                try {
                    val request =
                        GetItemsRequest(
                            personIds = listOf(itemId),
                            includeItemTypes = listOf(type),
                            fields = ItemRowFields,
                            recursive = true,
                            sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME),
                            // Films oldest first, shows newest first
                            sortOrder =
                                if (type == BaseItemKind.MOVIE) {
                                    listOf(SortOrder.ASCENDING, SortOrder.ASCENDING, SortOrder.ASCENDING)
                                } else {
                                    listOf(SortOrder.DESCENDING, SortOrder.DESCENDING, SortOrder.ASCENDING)
                                },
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
                        update.invoke(it, DataLoadingState.Success(pager))
                    }
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching $type for $itemId")
                    _state.update {
                        update.invoke(it, DataLoadingState.Error(ex))
                    }
                }
            }
        }

        /**
         * Connections from Seerr when that is chosen in the settings, else (also when Seerr has
         * none to give) the library's from Media Insights, then the pictures of the collections.
         * With neither nothing is set and the rows stay hidden
         */
        private suspend fun fetchConnections(person: BaseItem) {
            val fromSeerr = fetchSeerrConnections(person)
            val connections =
                fromSeerr?.connections ?: try {
                    mediaInsightsService.personConnections(itemId)
                } catch (ex: Exception) {
                    Timber.w(ex, "Error fetching library connections for %s", itemId)
                    null
                } ?: return
            val shown =
                connections.copy(
                    // Older plugins also list people with a single film together
                    directedBy = connections.directedBy.filter { it.filmsTogether >= 2 && it.itemIds.isNotEmpty() },
                    // Co-directors of the same films as one card when the plugin groups them
                    directorGroups =
                        (
                            connections.directorGroups
                                ?: connections.directedBy.map {
                                    CoStarGroup(members = listOf(it), filmsTogether = it.filmsTogether, items = it.items)
                                }
                        ).filter { it.filmsTogether >= 2 && it.members.isNotEmpty() && it.itemIds.isNotEmpty() },
                    frequentCoStars = connections.frequentCoStars.filter { it.filmsTogether >= 2 && it.itemIds.isNotEmpty() },
                    reunions = emptyList(),
                    // Acting and directing alike: a collection in both keeps the one with more films
                    themes =
                        (connections.themes + connections.directedThemes.orEmpty())
                            .filter { it.uuid != null && it.itemIds.isNotEmpty() }
                            .groupBy { it.id }
                            .map { (_, same) -> same.maxBy { it.films } }
                            .sortedByDescending { it.films }
                            .take(MAX_THEMES),
                    // The co-stars row: the plugin's groups when it has them (co-stars with
                    // exactly the same films in one card), otherwise one card per co-star
                    coStarGroups =
                        (
                            connections.coStarGroups
                                ?: connections.frequentCoStars.map {
                                    CoStarGroup(members = listOf(it), filmsTogether = it.filmsTogether, items = it.items)
                                }
                        ).filter { it.filmsTogether >= 2 && it.members.isNotEmpty() && it.itemIds.isNotEmpty() },
                    // For a director: the actors they often direct, grouped like the co-stars
                    directedGroups =
                        (
                            connections.directedGroups
                                ?: connections.frequentlyDirected.orEmpty().map {
                                    CoStarGroup(members = listOf(it), filmsTogether = it.filmsTogether, items = it.items)
                                }
                        ).filter { it.filmsTogether >= 2 && it.members.isNotEmpty() && it.itemIds.isNotEmpty() },
                )
            _state.update { it.copy(connections = shown, discoverFilms = fromSeerr?.films.orEmpty()) }
            if (fromSeerr != null) {
                _state.update { it.copy(themeImages = fromSeerr.themeImages) }
                return
            }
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

        /** Null when Seerr isn't the chosen source, or can't answer */
        private suspend fun fetchSeerrConnections(person: BaseItem): SeerrConnections? {
            val prefs = preferences.data.first()
            if (prefs.mediaInsightsPreferences.hideConnections ||
                prefs.interfacePreferences.discoverPreferences.personConnections !=
                PersonConnectionsSource.PERSON_CONNECTIONS_SEERR
            ) {
                return null
            }
            return try {
                seerrConnectionsService.connections(person)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Error fetching Seerr connections for %s", itemId)
                null
            }
        }

        /**
         * Opens a card's page. A person or collection from Seerr goes to the library's own page
         * when it has one, else a person goes to their Discover page
         */
        fun open(destination: Destination) {
            val tmdbId = (destination as? Destination.MediaItem)?.itemId?.tmdbId
            if (tmdbId == null) {
                navigationManager.navigateTo(destination)
                return
            }
            val type = (destination as Destination.MediaItem).type
            viewModelScope.launchIO {
                val found =
                    try {
                        findInLibrary(tmdbId, type, destination.itemId)
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (ex: Exception) {
                        Timber.w(ex, "Error looking up TMDB %s in the library", tmdbId)
                        null
                    }
                val target =
                    found?.let { Destination.MediaItem(it, type) }
                        ?: seerrPerson(destination.itemId)?.takeIf { type == BaseItemKind.PERSON }?.destination
                if (target != null) {
                    withContext(WholphinDispatchers.Main) { navigationManager.navigateTo(target) }
                }
            }
        }

        /** The person in the connection rows with this made-up id, as a Discover title */
        private fun seerrPerson(id: UUID): DiscoverItem? {
            val connections = _state.value.connections ?: return null
            val person =
                (
                    connections.directorGroups.orEmpty() +
                        connections.coStarGroups.orEmpty() +
                        connections.directedGroups.orEmpty()
                ).flatMap { it.members }
                    .firstOrNull { it.uuid == id } ?: return null
            return DiscoverItem(
                id = id.tmdbId ?: return null,
                type = SeerrItemType.PERSON,
                title = person.name,
                subtitle = null,
                overview = null,
                availability = SeerrAvailability.UNKNOWN,
                releaseDate = null,
                posterUrl = person.photoUrl,
                backDropUrl = null,
                logoUrl = null,
                jellyfinItemId = null,
            )
        }

        /** The library's person or collection with this TMDB id */
        private suspend fun findInLibrary(
            tmdbId: Int,
            type: BaseItemKind,
            id: UUID,
        ): UUID? {
            val candidates =
                if (type == BaseItemKind.PERSON) {
                    val name = seerrPerson(id)?.title ?: return null
                    api.personApi
                        .getPersons(searchTerm = name, limit = 5, fields = listOf(ItemFields.PROVIDER_IDS))
                        .content.items
                } else {
                    GetItemsRequestHandler
                        .execute(
                            api,
                            GetItemsRequest(
                                includeItemTypes = listOf(type),
                                fields = listOf(ItemFields.PROVIDER_IDS),
                                recursive = true,
                            ),
                        ).content.items
                }
            return candidates.firstOrNull { it.providerIds?.get("Tmdb") == tmdbId.toString() }?.id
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

        /** Fetches the films among [ids] that aren't loaded yet, for the carousels */
        fun loadFilms(ids: List<UUID>) {
            // Films from Seerr are all there already
            val missing = ids.filter { it.tmdbId == null && it !in _state.value.connectionItems && it !in requested }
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

        /**
         * Episodes the person is credited on (acting or directing) in series where they aren't in
         * the series' own credits, grouped per series, the series first by its newest episode
         */
        private suspend fun fetchEpisodeGroups(personId: UUID) {
            try {
                val seriesIds =
                    GetItemsRequestHandler
                        .execute(
                            api,
                            GetItemsRequest(
                                personIds = listOf(personId),
                                includeItemTypes = listOf(BaseItemKind.SERIES),
                                recursive = true,
                                limit = MAX_GROUP_ITEMS,
                            ),
                        ).content.items
                        .map { it.id }
                        .toSet()
                val episodes =
                    GetItemsRequestHandler
                        .execute(
                            api,
                            GetItemsRequest(
                                personIds = listOf(personId),
                                includeItemTypes = listOf(BaseItemKind.EPISODE),
                                // People, to tell guest roles from directing
                                fields = ItemRowFields + ItemFields.PEOPLE,
                                recursive = true,
                                sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.SORT_NAME),
                                sortOrder = listOf(SortOrder.ASCENDING, SortOrder.ASCENDING),
                                limit = MAX_GROUP_ITEMS,
                            ),
                        ).toBaseItems(api, false)
                        .filter { it.data.seriesId != null && it.data.seriesId !in seriesIds }

                // Directed, acted in, or both (then in both rows). Without people data: acted
                fun roles(episode: BaseItem): Set<Boolean> {
                    val credits =
                        episode.data.people
                            .orEmpty()
                            .filter { it.id == personId }
                            .map { it.type }
                    if (credits.isEmpty()) return setOf(false)
                    return buildSet {
                        if (PersonKind.DIRECTOR in credits) add(true)
                        if (PersonKind.ACTOR in credits || PersonKind.GUEST_STAR in credits) add(false)
                    }
                }
                val byRole =
                    episodes
                        .flatMap { ep -> roles(ep).map { directed -> directed to ep } }
                        .groupBy({ it.first }, { it.second })
                val bySeries = episodes.groupBy { it.data.seriesId!! }
                val series =
                    if (bySeries.isEmpty()) {
                        emptyMap()
                    } else {
                        GetItemsRequestHandler
                            .execute(api, GetItemsRequest(ids = bySeries.keys.toList(), fields = ItemRowFields))
                            .toBaseItems(api, false)
                            .associateBy { it.id }
                    }
                val groups =
                    byRole.flatMap { (directed, eps) ->
                        eps
                            .groupBy { it.data.seriesId!! }
                            .mapNotNull { (id, list) -> series[id]?.let { EpisodeGroup(it, list, directed) } }
                            .sortedByDescending {
                                it.episodes
                                    .last()
                                    .data.premiereDate
                            }
                    }
                _state.update { it.copy(episodeGroups = groups) }
            } catch (ex: Exception) {
                Timber.e(ex, "Error fetching episodes for %s", personId)
                _state.update { it.copy(episodeGroups = emptyList()) }
            }
        }

        fun setFavorite(favorite: Boolean) {
            viewModelScope.launchIO {
                favoriteWatchManager.trySetFavorite(itemId, favorite)
                updatePerson()
            }
        }
    }

private const val THEME_IMAGE_WIDTH = 480

private const val MAX_GROUP_ITEMS = 500
private const val MAX_THEMES = 4

/** A series and the person's episodes in it, oldest first */
data class EpisodeGroup(
    val series: BaseItem,
    val episodes: List<BaseItem>,
    // Directed rather than acted in
    val directed: Boolean = false,
)

data class PersonState(
    val person: DataLoadingState<BaseItem> = DataLoadingState.Pending,
    // From Media Insights; null without the plugin
    val connections: PersonConnections? = null,
    // Films loaded for the connection rows, by id
    val connectionItems: Map<UUID, BaseItem> = emptyMap(),
    // With connections from Seerr, their films by made-up id
    val discoverFilms: Map<UUID, DiscoverItem> = emptyMap(),
    // Collection id -> picture for the collection cards
    val themeImages: Map<String, String?> = emptyMap(),
    val movies: DataLoadingState<List<BaseItem?>> = DataLoadingState.Pending,
    val series: DataLoadingState<List<BaseItem?>> = DataLoadingState.Pending,
    // Episodes in series the person isn't credited on as a whole, per series; null until loaded
    val episodeGroups: List<EpisodeGroup>? = null,
    // The person's main department, then maybe a second one (such as an actor who also directs)
    val discoverGroups: List<PersonDiscoverGroup> = emptyList(),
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
            val discoverRows =
                remember(state.discoverGroups, maxItems) {
                    state.discoverGroups.mapIndexed { index, group ->
                        PersonDiscoverRow(
                            title = personDiscoverTitle(group.department, group.items),
                            items = group.items.take(maxItems),
                            // The full grid holds the main department's titles
                            viewMore = index == 0 && group.items.size > maxItems,
                        )
                    }
                }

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
                movies = state.movies,
                series = state.series,
                episodeGroups = state.episodeGroups,
                connections = state.connections,
                connectionItems = state.connectionItems,
                themeImages = state.themeImages,
                discoverFilms = state.discoverFilms,
                loadFilms = viewModel::loadFilms,
                onClickItem = { _, item ->
                    viewModel.navigationManager.navigateTo(item.destination())
                },
                onOpen = viewModel::open,
                overviewOnClick = { showOverviewDialog = true },
                favoriteOnClick = {
                    viewModel.setFavorite(!person.favorite)
                },
                discoverRows = discoverRows,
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
private const val DISCOVER_SECOND_ROW = DISCOVER_ROW + 1
private const val DIRECTED_ROW = 10
private const val THEMES_ROW = 11
private const val COSTARS_ROW = 13
private const val DIRECTED_CARDS_ROW = 20
private const val THEMES_CARDS_ROW = 21
private const val COSTARS_CARDS_ROW = 23
private const val EPISODE_CARDS_ROW = 24
private const val DIRECTING_ROW = 16
private const val DIRECTING_CARDS_ROW = 26
private const val DIRECTED_EPISODE_ROW = 15
private const val DIRECTED_EPISODE_CARDS_ROW = 25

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
    movies: DataLoadingState<List<BaseItem?>>,
    series: DataLoadingState<List<BaseItem?>>,
    episodeGroups: List<EpisodeGroup>?,
    connections: PersonConnections?,
    connectionItems: Map<UUID, BaseItem>,
    themeImages: Map<String, String?>,
    loadFilms: (List<UUID>) -> Unit,
    discoverRows: List<PersonDiscoverRow>,
    onClickItem: (Int, BaseItem) -> Unit,
    onOpen: (Destination) -> Unit,
    overviewOnClick: () -> Unit,
    favoriteOnClick: () -> Unit,
    onClickDiscover: (Int, DiscoverItem) -> Unit,
    onClickViewMoreDiscover: () -> Unit,
    modifier: Modifier = Modifier,
    // Films of connections from Seerr
    discoverFilms: Map<UUID, DiscoverItem> = emptyMap(),
) {
    val focusRequester = remember { FocusRequester() }
    // For the Discover rows that focus isn't going back to
    val discoverRowFocus = remember { List(2) { FocusRequester() } }
    val headerFocusRequester = remember { FocusRequester() }
    var position by rememberPosition()

    // "Movies (12)" and "TV shows (3)"; a tab without anything in it isn't shown. The counts are
    // the loaded rows' once there, Jellyfin's until then
    val movieTotal = (movies as? DataLoadingState.Success)?.data?.size ?: movieCount
    val seriesTotal = (series as? DataLoadingState.Success)?.data?.size ?: seriesCount
    // Series counted once, whether credited on the series or only on some of its episodes
    val showsTotal =
        seriesTotal +
            episodeGroups
                .orEmpty()
                .map { it.series.id }
                .distinct()
                .size
    val tabs =
        buildList {
            if (movieTotal > 0) add(PersonTab.MOVIES)
            if (showsTotal > 0) add(PersonTab.SHOWS)
        }
    val tabLabels =
        tabs.map {
            when (it) {
                PersonTab.MOVIES -> {
                    stringResource(R.string.person_tab_movies, movieTotal)
                }

                PersonTab.SHOWS -> {
                    stringResource(R.string.person_tab_shows, showsTotal)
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
    var openDirecting by rememberSaveable { mutableStateOf<String?>(null) }
    var openGuestSeries by rememberSaveable { mutableStateOf<String?>(null) }
    var openDirectedSeries by rememberSaveable { mutableStateOf<String?>(null) }
    // A group of co-stars whose members are shown in a dialog, to pick one to open
    var openGroup by remember { mutableStateOf<CoStarGroup?>(null) }
    // Directors' dialog leaves out the page's own person
    var openGroupIsDirectors by remember { mutableStateOf(false) }
    openGroup?.let { group ->
        CoStarGroupDialog(
            group = group,
            self = connections?.person?.takeIf { it.name.isNotBlank() && !openGroupIsDirectors },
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
            tabs.size > 1 && selectedTab != null -> tabRequesters.getOrNull(tabs.indexOf(selectedTab))?.tryRequestFocus()
            else -> headerFocusRequester.tryRequestFocus()
        }
    }
    var focusedOnHeader by remember { mutableStateOf(false) }

    // A connection card's films, oldest first; null until all are loaded
    fun filmCards(ids: List<UUID>): List<ConnectionFilmCard>? =
        ids
            .mapNotNull { id ->
                connectionItems[id]?.let { ConnectionFilmCard.Library(it) }
                    ?: discoverFilms[id]?.let { ConnectionFilmCard.Discover(it) }
            }.takeIf { it.size == ids.size }
            ?.oldestFirst()

    fun onClickCard(
        index: Int,
        card: ConnectionFilmCard,
    ) = when (card) {
        is ConnectionFilmCard.Library -> onClickItem(index, card.item)
        is ConnectionFilmCard.Discover -> onClickDiscover(index, card.item)
    }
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
        // Tabs only when both films and shows have something; otherwise just that content
        if (tabs.size > 1) {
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
                    // The tab already says "Movies (12)"
                    title = if (tabs.size > 1) "" else stringResource(R.string.movies_title),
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
                val directors = c.directorGroups.orEmpty()
                if (directors.isNotEmpty()) {
                    item {
                        // The first card is open until another gets focus
                        val directorKey = openDirector ?: directors.first().key
                        val films = directors.firstOrNull { it.key == directorKey }?.itemIds
                        LaunchedEffect(films) {
                            // Focus moving quickly along the row doesn't load every card's films
                            delay(300)
                            films?.let(loadFilms)
                        }
                        ConnectionTabRow(
                            title = stringResource(R.string.person_directed_by, firstName(name)),
                            entries = directors,
                            key = { it.key },
                            filmCount = { it.itemIds.size },
                            selectedKey = directorKey,
                            onSelect = { openDirector = it },
                            films = films?.let(::filmCards),
                            onClickFilm = { index, item ->
                                position = RowColumn(DIRECTED_ROW, index)
                                onClickCard(index, item)
                            },
                            carouselFocusIndex = position.column.takeIf { position.row == DIRECTED_ROW },
                            focusRequester = focusRequester,
                            modifier = Modifier.fillMaxWidth(),
                            cardFocusIndex = position.column.takeIf { position.row == DIRECTED_CARDS_ROW },
                        ) { index, group, mod ->
                            val single = group.members.singleOrNull()
                            if (single != null) {
                                DirectorPill(
                                    director = single.copy(filmsTogether = group.filmsTogether),
                                    selected = group.key == directorKey,
                                    onClick = {
                                        single.uuid?.let {
                                            position = RowColumn(DIRECTED_CARDS_ROW, index)
                                            onOpen(Destination.MediaItem(it, BaseItemKind.PERSON))
                                        }
                                    },
                                    onLongClick = {},
                                    modifier = mod,
                                )
                            } else {
                                // "Joel & Ethan Coen": one pill, the dialog lists them
                                CoStarGroupCard(
                                    group = group,
                                    selected = group.key == directorKey,
                                    showMemberCount = false,
                                    onClick = {
                                        position = RowColumn(DIRECTED_CARDS_ROW, index)
                                        openGroupIsDirectors = true
                                        openGroup = group
                                    },
                                    modifier = mod,
                                )
                            }
                        }
                    }
                }
                if (c.themes.isNotEmpty()) {
                    item {
                        val themeKey = openTheme ?: c.themes.first().id
                        val films = c.themes.firstOrNull { it.id == themeKey }?.itemIds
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
                            selectedKey = themeKey,
                            onSelect = { openTheme = it },
                            films = films?.let(::filmCards),
                            onClickFilm = { index, item ->
                                position = RowColumn(THEMES_ROW, index)
                                onClickCard(index, item)
                            },
                            carouselFocusIndex = position.column.takeIf { position.row == THEMES_ROW },
                            // The wide collection cards shrink more than the others
                            mutedScale = .76f,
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
                // The actors the person often acts with, then (for a director) the actors they
                // often direct; the same pills and group cards
                listOf(false, true).forEach { directing ->
                    val coStars = if (directing) c.directedGroups.orEmpty() else c.coStarGroups.orEmpty()
                    if (coStars.isEmpty()) return@forEach
                    val carouselRow = if (directing) DIRECTING_ROW else COSTARS_ROW
                    val cardsRow = if (directing) DIRECTING_CARDS_ROW else COSTARS_CARDS_ROW
                    item(key = "costars_$directing") {
                        val coStarKey = (if (directing) openDirecting else openCoStar) ?: coStars.first().key
                        val films = coStars.firstOrNull { it.key == coStarKey }?.itemIds
                        LaunchedEffect(films) {
                            // Focus moving quickly along the row doesn't load every card's films
                            delay(300)
                            films?.let(loadFilms)
                        }
                        ConnectionTabRow(
                            title =
                                stringResource(
                                    if (directing) R.string.person_often_directs else R.string.person_frequent_costars,
                                    firstName(name),
                                ),
                            entries = coStars,
                            key = { it.key },
                            filmCount = { it.itemIds.size },
                            selectedKey = coStarKey,
                            onSelect = { key ->
                                if (directing) {
                                    openDirecting = key
                                } else {
                                    openCoStar = key
                                }
                            },
                            films = films?.let(::filmCards),
                            onClickFilm = { index, item ->
                                position = RowColumn(carouselRow, index)
                                onClickCard(index, item)
                            },
                            carouselFocusIndex = position.column.takeIf { position.row == carouselRow },
                            focusRequester = focusRequester,
                            modifier = Modifier.fillMaxWidth(),
                            cardFocusIndex = position.column.takeIf { position.row == cardsRow },
                        ) { index, group, mod ->
                            val single = group.members.singleOrNull()
                            if (single != null) {
                                // Same pill as Directed by
                                DirectorPill(
                                    director = single.copy(filmsTogether = group.filmsTogether),
                                    selected = group.key == coStarKey,
                                    onClick = {
                                        single.uuid?.let {
                                            position = RowColumn(cardsRow, index)
                                            onOpen(Destination.MediaItem(it, BaseItemKind.PERSON))
                                        }
                                    },
                                    onLongClick = {},
                                    modifier = mod,
                                )
                            } else {
                                CoStarGroupCard(
                                    group = group,
                                    selected = group.key == coStarKey,
                                    onClick = {
                                        position = RowColumn(cardsRow, index)
                                        // The page's own person is first among co-stars, not among the actors they direct
                                        openGroupIsDirectors = directing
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
                    // Credited on the series as a whole. "Main roles" only beside the episode rows;
                    // alone, the tab already names it (or "TV shows" without tabs)
                    title =
                        when {
                            episodeGroups.orEmpty().isNotEmpty() -> stringResource(R.string.person_main_roles)
                            tabs.size > 1 -> ""
                            else -> stringResource(R.string.tv_shows_title)
                        },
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
            // Guest roles, then directed episodes, each grouped per series
            listOf(false, true).forEach { directed ->
                val groups = episodeGroups.orEmpty().filter { it.directed == directed }
                if (groups.isEmpty()) return@forEach
                val carouselRow = if (directed) DIRECTED_EPISODE_ROW else EPISODE_ROW
                val cardsRow = if (directed) DIRECTED_EPISODE_CARDS_ROW else EPISODE_CARDS_ROW
                item(key = "episodes_$directed") {
                    val openKey =
                        (if (directed) openDirectedSeries else openGuestSeries) ?: groups
                            .first()
                            .series.id
                            .toString()
                    val setOpen: (String) -> Unit = { key ->
                        if (directed) {
                            openDirectedSeries = key
                        } else {
                            openGuestSeries = key
                        }
                    }
                    ConnectionTabRow(
                        title = stringResource(if (directed) R.string.person_directed_episodes else R.string.person_guest_roles),
                        entries = groups,
                        key = { it.series.id.toString() },
                        filmCount = { it.episodes.size },
                        selectedKey = openKey,
                        onSelect = setOpen,
                        films =
                            groups
                                .firstOrNull { it.series.id.toString() == openKey }
                                ?.episodes
                                ?.map { ConnectionFilmCard.Library(it) },
                        onClickFilm = { index, item ->
                            position = RowColumn(carouselRow, index)
                            onClickCard(index, item)
                        },
                        wideCarousel = true,
                        carouselFocusIndex = position.column.takeIf { position.row == carouselRow },
                        focusRequester = focusRequester,
                        modifier = Modifier.fillMaxWidth(),
                        cardFocusIndex = position.column.takeIf { position.row == cardsRow },
                    ) { index, group, mod ->
                        EpisodeGroupCard(
                            group = group,
                            onClick = {
                                position = RowColumn(cardsRow, index)
                                onClickItem(index, group.series)
                            },
                            modifier = mod,
                        )
                    }
                }
            }
        }
        discoverRows.forEachIndexed { rowIndex, discoverRow ->
            val rowId = if (rowIndex == 0) DISCOVER_ROW else DISCOVER_SECOND_ROW
            item {
                DiscoverRow(
                    row =
                        DiscoverRowData(
                            ResArgStringProvider(discoverRow.title, name),
                            DataLoadingState.Success(discoverRow.items),
                            DiscoverRequestType.UNKNOWN,
                        ),
                    onClickItem = { index: Int, item: DiscoverItem ->
                        position = RowColumn(rowId, index)
                        onClickDiscover.invoke(index, item)
                    },
                    onLongClickItem = { _, _ -> },
                    onCardFocus = {},
                    // Focus goes back only to the row it was in
                    focusRequester = if (position.row == rowId) focusRequester else discoverRowFocus[rowIndex.coerceAtMost(1)],
                    enableViewMore = discoverRow.viewMore,
                    onClickViewMore = {
                        position = RowColumn(rowId, discoverRow.items.size)
                        onClickViewMoreDiscover.invoke()
                    },
                )
            }
        }
        item { Spacer(Modifier.height(Spacing.section)) }
    }
}

/** Films by release, oldest first */
private fun List<ConnectionFilmCard>.oldestFirst(): List<ConnectionFilmCard> =
    sortedWith(
        compareBy<ConnectionFilmCard>(
            {
                when (it) {
                    is ConnectionFilmCard.Library -> {
                        it.item.data.premiereDate
                            ?.toLocalDate()
                            ?: it.item.data.productionYear
                                ?.let { y -> LocalDate.of(y, 1, 1) }
                    }

                    is ConnectionFilmCard.Discover -> {
                        it.item.releaseDate
                    }
                }
            },
            {
                when (it) {
                    is ConnectionFilmCard.Library -> it.item.name
                    is ConnectionFilmCard.Discover -> it.item.title
                }
            },
        ),
    )

/** The first word of a name, for headings like "Anna keeps returning in" */
private fun firstName(name: String): String = name.trim().substringBefore(' ').ifBlank { name }

fun rowTitle(
    prefix: String,
    state: DataLoadingState<List<BaseItem?>>,
): String =
    if (state is DataLoadingState.Success) {
        "$prefix (${state.data.size})"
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

/** A Discover row on a person's page: its heading (with the name as argument), titles and whether "View more" shows */
data class PersonDiscoverRow(
    @param:StringRes val title: Int,
    val items: List<DiscoverItem>,
    val viewMore: Boolean,
)
