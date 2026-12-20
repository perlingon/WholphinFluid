package com.github.damontecres.wholphin.ui.search

import android.content.Context
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.datastore.core.DataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.preferences.WATCHLIST_DEFAULT_NAME
import com.github.damontecres.wholphin.preferences.updateSearchPreferences
import com.github.damontecres.wholphin.services.CollectionNames
import com.github.damontecres.wholphin.services.CollectionTreeService
import com.github.damontecres.wholphin.services.FavoriteWatchManager
import com.github.damontecres.wholphin.services.FrequentPeopleService
import com.github.damontecres.wholphin.services.ImageUrlService
import com.github.damontecres.wholphin.services.KeyValueService
import com.github.damontecres.wholphin.services.LiveTvService
import com.github.damontecres.wholphin.services.MediaInsightsService
import com.github.damontecres.wholphin.services.MediaManagementService
import com.github.damontecres.wholphin.services.NavDrawerService
import com.github.damontecres.wholphin.services.NavigationManager
import com.github.damontecres.wholphin.services.PlaylistCreator
import com.github.damontecres.wholphin.services.SeerrService
import com.github.damontecres.wholphin.services.ServerReportService
import com.github.damontecres.wholphin.services.UserPreferencesService
import com.github.damontecres.wholphin.services.deleteItem
import com.github.damontecres.wholphin.ui.ProgramItemFields
import com.github.damontecres.wholphin.ui.SlimItemFields
import com.github.damontecres.wholphin.ui.components.ContextMenuProvider
import com.github.damontecres.wholphin.ui.components.VoiceInputManager
import com.github.damontecres.wholphin.ui.components.baseItemKinds
import com.github.damontecres.wholphin.ui.data.RowColumn
import com.github.damontecres.wholphin.ui.detail.livetv.ProgramDialogState
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.launchDefault
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.search.words.SearchLanguage
import com.github.damontecres.wholphin.ui.search.words.Swedish
import com.github.damontecres.wholphin.ui.showToast
import com.github.damontecres.wholphin.ui.toBaseItems
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.ExceptionHandler
import com.github.damontecres.wholphin.util.SearchRelevance
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.artistApi
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.personApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetPlaylistItemsRequest
import timber.log.Timber
import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class SearchViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        val api: ApiClient,
        val navigationManager: NavigationManager,
        val appPreferences: DataStore<AppPreferences>,
        private val seerrService: SeerrService,
        val voiceInputManager: VoiceInputManager,
        val userPreferencesService: UserPreferencesService,
        private val serverRepository: ServerRepository,
        private val favoriteWatchManager: FavoriteWatchManager,
        private val mediaManagementService: MediaManagementService,
        private val serverReportService: ServerReportService,
        private val liveTvService: LiveTvService,
        private val keyValueService: KeyValueService,
        private val navDrawerService: NavDrawerService,
        private val collectionTreeService: CollectionTreeService,
        private val frequentPeopleService: FrequentPeopleService,
        private val mediaInsightsService: MediaInsightsService,
        private val imageUrlService: ImageUrlService,
        private val playlistCreator: PlaylistCreator,
    ) : ViewModel(),
        ContextMenuProvider {
        val seerrActive =
            seerrService.active.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = false,
            )

        private val _state = MutableStateFlow(SearchState())
        val state: StateFlow<SearchState> = _state
        val position = MutableStateFlow(RowColumn(0, 0))

        private var currentQuery: String? = null

        // The current search without a type word in front ("filmer från 90-talet" →
        // "från 90-talet"): what each row looks up
        @Volatile
        private var currentSearchText: String? = null

        /** The words of the current search (lower case) that found movies or shows by a tag or genre */
        val labelWords = MutableStateFlow<Set<String>>(emptySet())

        /**
         * The words and people of the search that movies and shows must match (lower case, see
         * [SearchToken.key]); the other words are optional and only rank the results
         */
        val requiredWords = MutableStateFlow<Set<String>>(emptySet())

        /** Words made optional although "och" would need them (lower case), see [SearchQuery] */
        val optionalWords = MutableStateFlow<Set<String>>(emptySet())

        /** People named in the search (lower-case name to person), each shown as one word in the heading */
        val searchPeople = MutableStateFlow<Map<String, SearchPerson>>(emptyMap())

        /** Tags and genres of several words in the search (lower case), each shown as one word in the heading */
        val searchPhrases = MutableStateFlow<Set<String>>(emptySet())

        // Words of several words picked from the suggestions (lower case), also when the library
        // has them only in another language
        private val pickedPhrases: MutableSet<String> =
            java.util.concurrent.ConcurrentHashMap
                .newKeySet()

        /** A suggestion was picked: one of several words stays one word in the search */
        fun suggestionPicked(
            text: String,
            required: Boolean = false,
        ) {
            val words = queryWords(text)
            if (words.size > 1) pickedPhrases.add(words.joinToString(" ").lowercase())
            // Kept once the search has the word, as it then is a whole word of the search
            if (required) requiredWords.update { it + words.joinToString(" ").lowercase() }
        }

        /**
         * The library's tags, genres and collection names of several words, and picked suggestions of several words,
         * that are in the search as whole words
         */
        private suspend fun phrasesIn(query: String): Set<String> {
            val text = queryWords(query).joinToString(" ")
            val found =
                if (' ' !in text) {
                    emptySet()
                } else {
                    val local = localLabels()
                    // Collection names too, the part after a "TV · " style prefix included
                    val collections =
                        CollectionNames.allShown().flatMap { name -> listOf(name, name.substringAfterLast('·')) }
                    (local?.tags.orEmpty() + local?.genres.orEmpty() + collections)
                        .map { name -> queryWords(name).filter { w -> w.any { it.isLetterOrDigit() } }.joinToString(" ").lowercase() }
                        .filter { ' ' in it }
                        .plus(pickedPhrases)
                        .filterTo(HashSet()) { wholeWords(it).containsMatchIn(text) }
                }
            if (currentSearchText == query) searchPhrases.value = found
            return found
        }

        /** For movies and shows in the results: the people named in the search who are in them */
        val itemPeople = MutableStateFlow<Map<UUID, List<SearchPerson>>>(emptyMap())
        private var combinedMode = false

        private val _programDialogState = MutableStateFlow(ProgramDialogState())
        val programDialogState: StateFlow<ProgramDialogState> = _programDialogState

        private var userLibraryTypes: Set<BaseItemKind> = emptySet()

        init {
            init()
        }

        private fun init() {
            // Again whenever the libraries change: made at app start, the model can come before
            // the libraries are known, and would then search no movies or shows at all
            viewModelScope.launchDefault {
                navDrawerService.state
                    .map { state -> state.allLibraries.flatMap { it.collectionType.baseItemKinds }.toSet() }
                    .distinctUntilChanged()
                    .collect { types -> setSearchableTypes(types) }
            }
        }

        private suspend fun setSearchableTypes(libraryTypes: Set<BaseItemKind>) {
            run {
                // One block, so the state below is set together
                userLibraryTypes = libraryTypes

                // WholphinFluid: search always includes every type. The search options were
                // removed with the search side panel, so earlier exclusions are ignored
                val excludedSearchableTypes = emptyList<BaseItemKind>()
                val discoverEnabled =
                    serverRepository.currentUser?.id?.let { userId ->
                        try {
                            keyValueService
                                .get(
                                    userId,
                                    INCLUDE_DISCOVER_KEY,
                                    true,
                                ).firstOrNull()
                        } catch (ex: Exception) {
                            Timber.e(ex, "Error occurred fetching excluded search types")
                            true
                        }
                    } ?: true
                val searchableTypes = determineSearchableTypes(excludedSearchableTypes)
                val possibleSearchableTypes = determineSearchableTypes(emptyList())
                _state.update {
                    it.copy(
                        discoverEnabled = discoverEnabled,
                        includedSearchableTypes = searchableTypes,
                        possibleSearchableTypes = possibleSearchableTypes,
                        excludedSearchableTypes = excludedSearchableTypes,
                        results =
                            SnapshotStateMap<BaseItemKind, SearchResult>().apply {
                                searchableTypes.forEach { put(it, SearchResult.NoQuery) }
                            },
                    )
                }
            }
            // A search made before the libraries were known is done again
            currentQuery?.let { search(it, combinedMode, force = true) }
        }

        private fun determineSearchableTypes(excludedSearchableTypes: List<BaseItemKind>): List<BaseItemKind> {
            val tvAccess = serverRepository.currentUserDto?.tvAccess == true
            val searchableTypes =
                allSearchableTypes.filter {
                    val excluded = excludedSearchableTypes.contains(it)
                    // Only include if there's a relevant, accessible library
                    val hasLibrary = userLibraryTypes.contains(it)
                    when (it) {
                        // No library type for person; playlists are searched whether or not
                        // the server lists a playlists library
                        BaseItemKind.PERSON, BaseItemKind.PLAYLIST -> !excluded

                        // Remove live tv search if user doesn't have access
                        BaseItemKind.TV_CHANNEL,
                        BaseItemKind.LIVE_TV_PROGRAM,
                        BaseItemKind.TV_PROGRAM,
                        BaseItemKind.PROGRAM,
                        -> tvAccess && !excluded

                        else -> hasLibrary && !excluded
                    }
                }
            return searchableTypes
        }

        fun search(
            query: String?,
            combined: Boolean = false,
            force: Boolean = false,
        ) {
            if (currentQuery == query && combinedMode == combined && !force) {
                return
            }
            currentQuery = query
            // "filmer …", "serier med …": only those rows are searched, for the rest of the words
            val typed = query?.let { typeFilter(it, libraryNamesAtStart(it)) }
            val searchText = typed?.second ?: query
            currentSearchText = searchText
            combinedMode = combined
            // A search still running for an earlier query stops, so its results can't land on
            // this one's
            searchJobs.forEach { it.cancel() }
            searchJobs.clear()
            val generation = ++searchGeneration
            labelWords.value = emptySet()
            itemPeople.value = emptyMap()
            // A required word that was taken out of the search is no longer required
            requiredWords.update { keys -> keys.filterTo(HashSet()) { query != null && wholeWords(it).containsMatchIn(query) } }
            optionalWords.update { keys -> keys.filterTo(HashSet()) { query != null && wholeWords(it).containsMatchIn(query) } }
            // The same search done a moment ago: its results straight away, without asking the
            // server again
            val cacheKey = query?.takeIf { it.isNotBlank() && !combined }?.let { cacheKey(it) }
            val cached = cacheKey?.let { key -> synchronized(resultCache) { resultCache[key] } }?.takeIf { it.fresh() }
            if (cached != null && query != null) {
                Timber.v("Search for '%s' from the cache", query)
                labelWords.value = cached.labelWords
                itemPeople.value = cached.itemPeople
                searchPeople.value = cached.people
                searchPhrases.value = cached.phrases
                _state.update {
                    it.copy(
                        results = SnapshotStateMap<BaseItemKind, SearchResult>().apply { putAll(cached.results) },
                        combinedResults = SearchResult.Searching,
                    )
                }
                searchJobs += searchSeerr(query)
                return
            }
            if (query.isNotNullOrBlank()) {
                _state.update {
                    it.copy(
                        results =
                            SnapshotStateMap<BaseItemKind, SearchResult>().apply {
                                it.includedSearchableTypes.forEach {
                                    put(it, SearchResult.Searching)
                                }
                            },
                        combinedResults = SearchResult.Searching,
                    )
                }
                if (combined) {
                    searchJobs += searchCombined(query)
                } else if (typed == null && searchTypeOf(query!!) != null) {
                    // Only a type word ("serier"): that kind of titles, the newest added first
                    val kinds = searchTypeOf(query)!!
                    state.value.includedSearchableTypes.forEach { type ->
                        if (type in kinds && type in NewestTypes) {
                            searchJobs += newestOf(query, type, generation)
                        } else {
                            _state.value.results[type] = SearchResult.Success(emptyList())
                        }
                    }
                    return
                } else {
                    state.value.includedSearchableTypes.forEach { type ->
                        if (typed != null && type !in typed.first) {
                            _state.value.results[type] = SearchResult.Success(emptyList())
                        } else {
                            searchJobs += searchType(searchText!!, type, generation)
                        }
                    }
                }
                searchJobs += searchSeerr(searchText!!)
            } else {
                _state.update {
                    it.copy(
                        results =
                            SnapshotStateMap<BaseItemKind, SearchResult>().apply {
                                it.includedSearchableTypes.forEach {
                                    put(it, SearchResult.NoQuery)
                                }
                            },
                        combinedResults = SearchResult.NoQuery,
                    )
                }
            }
        }

        /** Makes a word or person of the search required, or optional again, and searches again */
        fun toggleRequired(
            key: String,
            neededByOperators: Boolean = false,
        ) {
            // A word "och" needs is made optional (or needed again) on its own
            if (neededByOperators) {
                optionalWords.update { if (key in it) it - key else it + key }
            } else {
                requiredWords.update { if (key in it) it - key else it + key }
            }
            currentQuery?.let { search(it, combinedMode, force = true) }
        }

        /** Sets which words are required (lower case), for a search about to change */
        fun setRequired(keys: Set<String>) {
            requiredWords.value = keys
            optionalWords.value = emptySet()
        }

        /** Makes every word of the search optional again, and searches again */
        fun makeAllOptional() {
            requiredWords.value = emptySet()
            optionalWords.value = emptySet()
            currentQuery?.let { search(it, combinedMode, force = true) }
        }

        private fun searchType(
            query: String,
            type: BaseItemKind,
            generation: Int,
        ): Job =
            viewModelScope.launchIO {
                try {
                    val required = requiredWords.value
                    val people =
                        if (type == BaseItemKind.MOVIE ||
                            type == BaseItemKind.SERIES ||
                            type == BaseItemKind.PERSON ||
                            type == BaseItemKind.EPISODE
                        ) {
                            peopleIn(query)
                        } else {
                            emptyMap()
                        }
                    // Tags and genres of several words in the search, each one word ("based on true story")
                    val phrases =
                        if (type == BaseItemKind.MOVIE ||
                            type == BaseItemKind.SERIES ||
                            type == BaseItemKind.EPISODE ||
                            type == BaseItemKind.PERSON
                        ) {
                            phrasesIn(query)
                        } else {
                            emptySet()
                        }
                    // People named in the search come first among the people (required ones first),
                    // then people credited in two or more titles
                    var namedOrder = emptyMap<UUID, Int>()
                    var frequentIds = emptySet<UUID>()
                    // Movies and shows: how many of the search's words each one matches
                    val wordRanks = HashMap<UUID, WordRank>()
                    val items: List<BaseItem> =
                        when (type) {
                            BaseItemKind.LIVE_TV_PROGRAM -> {
                                val request =
                                    GetItemsRequest(
                                        searchTerm = query,
                                        recursive = true,
                                        includeItemTypes = listOf(type),
                                        fields = ProgramItemFields,
                                        limit = SEARCH_LIMIT,
                                        enableTotalRecordCount = false,
                                    )
                                api.libraryApi.getItems(request).toBaseItems(api, false)
                            }

                            BaseItemKind.MUSIC_ARTIST -> {
                                api.artistApi
                                    .getArtists(
                                        searchTerm = query,
                                        fields = SlimItemFields,
                                        limit = SEARCH_LIMIT,
                                        enableTotalRecordCount = false,
                                    ).toBaseItems(api, false)
                            }

                            BaseItemKind.PERSON -> {
                                val server =
                                    api.personApi
                                        .getPersons(
                                            searchTerm = query,
                                            // How many titles each person has (see libraryAppearances)
                                            fields = SlimItemFields + ItemFields.ITEM_COUNTS,
                                            limit = SEARCH_LIMIT,
                                        ).toBaseItems(api, false)
                                val named = namedPeople(query, people, phrases, required)
                                namedOrder = named.withIndex().associate { it.value.id to it.index }
                                val frequent = frequentPeople(query).filter { it.id !in namedOrder }
                                frequentIds = frequent.mapTo(HashSet()) { it.id }
                                named + frequent + server.filter { it.id !in frequentIds && it.id !in namedOrder }
                            }

                            else -> {
                                val request =
                                    GetItemsRequest(
                                        searchTerm = query,
                                        recursive = true,
                                        includeItemTypes = listOf(type),
                                        fields = SlimItemFields,
                                        limit = SEARCH_LIMIT,
                                        enableTotalRecordCount = false,
                                    )
                                if (type == BaseItemKind.MOVIE || type == BaseItemKind.SERIES) {
                                    moviesOrShows(query, type, wordRanks, people, phrases, required)
                                } else {
                                    val found = api.libraryApi.getItems(request).toBaseItems(api, false)
                                    if (type == BaseItemKind.EPISODE) {
                                        val byTitle = if (found.isEmpty()) episodesByWords(query, wordRanks) else found
                                        val episodes =
                                            (
                                                byTitle +
                                                    episodesWithPeople(
                                                        query,
                                                        people,
                                                        phrases,
                                                        wordRanks,
                                                    )
                                            ).distinctBy { it.id }
                                        requiredEpisodes(episodes, query, people, phrases, required)
                                    } else if (type == BaseItemKind.BOX_SET) {
                                        // Also the collections named by a word of the search, whose
                                        // movies and shows count as matches of that word
                                        val words = searchTokens(query, people.keys, phrases).filter { !it.isPerson }.take(MAX_SEARCH_WORDS)
                                        // Collections named by a word in the app's language too
                                        val translated =
                                            mediaInsightsService.searchLabels(words.joinToString(" ") { labelForm(it.text) })
                                        val byWord =
                                            words
                                                .map { token ->
                                                    val names =
                                                        translated
                                                            ?.words
                                                            ?.firstOrNull { it.word.equals(token.text, ignoreCase = true) }
                                                            ?.collections
                                                            ?: translated?.collections.takeIf { words.size == 1 }
                                                    val word = centuryYears(labelForm(token.text)) ?: token.text
                                                    async { token.key to collectionsNamed(word, names.orEmpty()) }
                                                }.awaitAll()
                                                .toMap()
                                        val all = (found + byWord.values.flatten()).distinctBy { it.id }
                                        // Needed words (Måste, or och/eller) count here too: a
                                        // collection is kept when its name meets every needed group.
                                        // A group with a person can't be met by a name and is left out
                                        val parsed = searchQuery(query, people.keys, phrases)
                                        val groups =
                                            (
                                                if (parsed.hasOperators) {
                                                    parsed.neededGroups(optionalWords.value, required)
                                                } else {
                                                    parsed.tokens.filter { it.key in required }.map { listOf(it) }
                                                }
                                            ).filter { group ->
                                                group.none { it.isPerson || releaseYears(it.text) != null || userList(it.text) != null }
                                            }

                                        fun names(
                                            item: BaseItem,
                                            token: SearchToken,
                                        ): Boolean {
                                            if (byWord[token.key].orEmpty().any { it.id == item.id }) return true
                                            val whole = wholeWords(token.text)
                                            return whole.containsMatchIn(item.data.name.orEmpty()) ||
                                                whole.containsMatchIn(item.name.orEmpty())
                                        }
                                        all.filter { item -> groups.all { group -> group.any { names(item, it) } } }
                                    } else {
                                        found
                                    }
                                }
                            }
                        }
                    // Closest matches first. People credited in two or more titles come before
                    // everyone else; among people who match equally closely, the ones with the most
                    // movies and shows in the library come first
                    val sorted =
                        items.sortedWith(
                            compareBy<BaseItem> {
                                namedOrder[it.id] ?: if (it.id in frequentIds) namedOrder.size else namedOrder.size + 1
                            }.thenByDescending { wordRanks[it.id]?.words ?: 0 }
                                .thenByDescending { wordRanks[it.id]?.titleWords ?: 0 }
                                // Found by title: closest title first. Found only by tags, genres or
                                // people: best rated first (Jellyfin's community rating), then newest
                                // (how alike the title is says nothing there)
                                .thenBy { if (wordRanks[it.id]?.titleWords == 0) 0 else SearchRelevance.score(it, query) }
                                .thenByDescending { if (wordRanks[it.id]?.titleWords == 0) it.data.communityRating else null }
                                .thenByDescending {
                                    if (wordRanks[it.id]?.titleWords == 0) it.data.productionYear ?: it.data.premiereDate?.year else null
                                }.thenByDescending { it.libraryAppearances },
                        )
                    val shown = if (wordRanks.isEmpty()) sorted else sorted.take(SEARCH_LIMIT)
                    Timber.v("Search finished for %s, %s results", type, shown.size)
                    if (generation == searchGeneration) {
                        _state.value.results[type] = SearchResult.Success(shown)
                        rememberIfDone(query, generation)
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Exception searching for $type")
                    if (generation == searchGeneration) _state.value.results[type] = SearchResult.Error(ex)
                }
            }

        /** The newest added titles of [type], for a search of only a type word */
        private fun newestOf(
            query: String,
            type: BaseItemKind,
            generation: Int,
        ): Job =
            viewModelScope.launchIO {
                try {
                    val request =
                        GetItemsRequest(
                            recursive = true,
                            includeItemTypes = listOf(type),
                            fields = SlimItemFields,
                            sortBy = listOf(ItemSortBy.DATE_CREATED),
                            sortOrder = listOf(SortOrder.DESCENDING),
                            limit = SEARCH_LIMIT,
                            enableTotalRecordCount = false,
                        )
                    val items = api.libraryApi.getItems(request).toBaseItems(api, false)
                    if (generation == searchGeneration) {
                        _state.value.results[type] = SearchResult.Success(items)
                        rememberIfDone(query, generation)
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Exception listing the newest $type")
                    if (generation == searchGeneration) _state.value.results[type] = SearchResult.Error(ex)
                }
            }

        // The searches running for the current query (one for each type, and Discover)
        private val searchJobs = mutableListOf<Job>()

        // Counts searches, so a search that finishes after a newer one started leaves no results
        @Volatile
        private var searchGeneration = 0

        // Finished searches by query and required/optional words, for SEARCH_CACHE_KEEP_MS; the
        // oldest goes once there are SEARCH_CACHE_SIZE. Cleared when an item of the results changes
        private val resultCache =
            object : LinkedHashMap<String, CachedSearch>(16, .75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearch>?) = size > SEARCH_CACHE_SIZE
            }

        private class CachedSearch(
            val results: Map<BaseItemKind, SearchResult>,
            val labelWords: Set<String>,
            val itemPeople: Map<UUID, List<SearchPerson>>,
            val people: Map<String, SearchPerson>,
            val phrases: Set<String>,
            val at: Long = System.currentTimeMillis(),
        ) {
            fun fresh() = System.currentTimeMillis() - at < SEARCH_CACHE_KEEP_MS
        }

        private fun cacheKey(query: String) =
            listOf(
                queryWords(query).joinToString(" ").lowercase(),
                requiredWords.value.sorted().joinToString("|"),
                optionalWords.value.sorted().joinToString("|"),
                pickedPhrases.sorted().joinToString("|"),
            ).joinToString("\n")

        // Once every type has its results, the search is kept for when it is done again
        private fun rememberIfDone(
            query: String,
            generation: Int,
        ) {
            val results = _state.value.results.toMap()
            if (results.values.any { it !is SearchResult.Success }) return
            if (generation != searchGeneration || currentSearchText != query) return
            val entry =
                CachedSearch(
                    results = results,
                    labelWords = labelWords.value,
                    itemPeople = itemPeople.value,
                    people = searchPeople.value,
                    phrases = searchPhrases.value,
                )
            val key = currentQuery ?: return
            synchronized(resultCache) { resultCache[cacheKey(key)] = entry }
        }

        private fun clearResultCache() = synchronized(resultCache) { resultCache.clear() }

        /**
         * The people credited in two or more titles whose names match: from the Media Insights
         * plugin when the server has it, else from the app's own saved list
         */
        private suspend fun frequentPeople(query: String): List<BaseItem> {
            val ids = mediaInsightsService.searchPeople(query, SEARCH_LIMIT)
            if (ids == null) {
                return frequentPeopleService
                    .current()
                    .filter { SearchRelevance.score(it.name, BaseItemKind.PERSON, query) <= FREQUENT_PERSON_MIN_MATCH }
                    .map { BaseItem.from(it.toDto(), api) }
            }
            if (ids.isEmpty()) return emptyList()
            val byId =
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            ids = ids,
                            fields = SlimItemFields + ItemFields.ITEM_COUNTS,
                            enableTotalRecordCount = false,
                        ),
                    ).toBaseItems(api, false)
                    .associateBy { it.id }
            return ids.mapNotNull { byId[it] }
        }

        /** The people named in the search, in search order, required ones first */
        private suspend fun namedPeople(
            query: String,
            people: Map<String, SearchPerson>,
            phrases: Set<String>,
            required: Set<String>,
        ): List<BaseItem> {
            val named =
                searchTokens(query, people.keys, phrases)
                    .filter { it.isPerson }
                    .sortedBy { if (it.key in required) 0 else 1 }
                    .mapNotNull { people[it.key]?.id }
            if (named.isEmpty()) return emptyList()
            val byId =
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            ids = named,
                            fields = SlimItemFields + ItemFields.ITEM_COUNTS,
                            enableTotalRecordCount = false,
                        ),
                    ).toBaseItems(api, false)
                    .associateBy { it.id }
            return named.mapNotNull { byId[it] }
        }

        // Names of two or three words already looked up (lower case), with the person or null
        private val personLookups = HashMap<String, SearchPerson?>()
        private val personMutex = Mutex()

        /**
         * People named in the search: each run of two or three words that is exactly a person's
         * name in the library ("leonardo dicaprio"). Single words stay words
         */
        private suspend fun peopleIn(query: String): Map<String, SearchPerson> {
            val runs = nameRuns(query)
            // A single word may be a surname, unless it is a tag or genre of the library
            val labelNames =
                localLabels()?.let { (it.tags + it.genres).mapTo(HashSet()) { label -> label.lowercase() } }.orEmpty()
            val surnames = surnameWords(query).filter { it !in labelNames }
            if (runs.isEmpty() && surnames.isEmpty()) {
                if (currentSearchText == query) searchPeople.value = emptyMap()
                return emptyMap()
            }
            val found =
                personMutex.withLock {
                    coroutineScope {
                        (
                            runs.filter { it !in personLookups }.map { run -> async { run to findPerson(run) } } +
                                surnames.filter { it !in personLookups }.map { word -> async { word to findBySurname(word) } }
                        ).awaitAll()
                            .forEach { (run, person) -> personLookups[run] = person }
                    }
                    (runs + surnames).mapNotNull { run -> personLookups[run]?.let { run to it } }.toMap()
                }
            if (currentSearchText == query) searchPeople.value = found
            return found
        }

        private suspend fun findPerson(name: String): SearchPerson? =
            try {
                api.personApi
                    .getPersons(searchTerm = name, limit = 5)
                    .content.items
                    .firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?.let {
                        SearchPerson(
                            id = it.id,
                            name = it.name.orEmpty(),
                            imageUrl =
                                imageUrlService.getItemImageUrl(
                                    itemId = it.id,
                                    imageType = ImageType.PRIMARY,
                                    fillHeight = PERSON_IMAGE_HEIGHT,
                                    tag = it.imageTags?.get(ImageType.PRIMARY),
                                ),
                        )
                    }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Could not look up a person for the search")
                null
            }

        /**
         * The person whose last name is [word], among people in at least two titles of the library;
         * with several, the one in the most titles. A word that is in a movie or show title of the
         * library is an ordinary word, not a surname: such a person needs their full name
         */
        private suspend fun findBySurname(word: String): SearchPerson? =
            try {
                val whole = wholeWords(word)
                val inTitles =
                    listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES).any { type ->
                        titleSearch(word, type, SURNAME_LOOKUP_LIMIT).any { whole.containsMatchIn(it.name.orEmpty()) }
                    }
                if (inTitles) {
                    Timber.i("Search: '%s' is in a title, not read as a surname", word)
                    null
                } else {
                    fun hasSurname(name: String?) = name?.trim()?.substringAfterLast(' ')?.equals(word, ignoreCase = true) == true
                    // The people credited in two or more titles (Media Insights, or the app's own
                    // list), most titles first; else the server's people with their title counts
                    val frequent = frequentPeople(word).filter { hasSurname(it.name) }
                    val person =
                        frequent.maxByOrNull { it.libraryAppearances }?.let { it.id to it.name to it.data.imageTags }
                            ?: api.personApi
                                .getPersons(searchTerm = word, limit = SURNAME_LOOKUP_LIMIT, fields = listOf(ItemFields.ITEM_COUNTS))
                                .content.items
                                .filter { hasSurname(it.name) && (it.movieCount ?: 0) + (it.seriesCount ?: 0) >= 2 }
                                .maxByOrNull { (it.movieCount ?: 0) + (it.seriesCount ?: 0) }
                                ?.let { it.id to it.name to it.imageTags }
                    Timber.i("Search: surname '%s' -> %s (%d frequent with that surname)", word, person?.first?.second, frequent.size)
                    person?.let { (idName, tags) ->
                        val (id, name) = idName
                        SearchPerson(
                            id = id,
                            name = name.orEmpty(),
                            imageUrl =
                                imageUrlService.getItemImageUrl(
                                    itemId = id,
                                    imageType = ImageType.PRIMARY,
                                    fillHeight = PERSON_IMAGE_HEIGHT,
                                    tag = tags?.get(ImageType.PRIMARY),
                                ),
                        )
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Could not look up a surname for the search")
                null
            }

        // The library's tags and genres, read once for the person on this page
        private var labels: Labels? = null
        private val labelsMutex = Mutex()

        private class Labels(
            val tags: List<String>,
            val genres: List<String>,
        )

        private suspend fun labels(): Labels =
            labelsMutex.withLock {
                labels ?: run {
                    val filters =
                        api.filterApi
                            .getQueryFiltersLegacy(
                                userId = serverRepository.currentUser?.id,
                                includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
                            ).content
                    // Years before the library's first title are when a story is set, not released
                    filters.years
                        ?.filter { it > 0 }
                        ?.minOrNull()
                        ?.let { EarliestRelease = it }
                    Labels(filters.tags.orEmpty(), filters.genres.orEmpty()).also { labels = it }
                }
            }

        /**
         * Words to offer for the word being typed: genres, tags and people credited in two or more
         * titles with a word starting with [prefix]. From the Media Insights plugin, else from the
         * library's own tags and genres and the app's saved list of people
         */
        suspend fun suggestions(prefix: String): List<String> {
            val p = prefix.trim()
            if (p.isEmpty()) return emptyList()
            mediaInsightsService.suggest(p, MAX_SUGGESTIONS)?.let { return it }
            val start = wordStart(p)
            val local = localLabels()
            val labels =
                (local?.genres.orEmpty() + local?.tags.orEmpty())
                    .mapNotNull { text -> start.find(text)?.let { text to if (it.range.first == 0) 0 else 1 } }
            val people =
                frequentPeopleService
                    .current()
                    .mapNotNull { person -> start.find(person.name)?.let { person.name to if (it.range.first == 0) 0 else 1 } }
            // Genres and tags first; people only in the places left, at most two of them while any
            // genre or tag matches (there can be thousands of people)
            val words =
                labels
                    .sortedBy { it.second }
                    .map { it.first }
                    .distinctBy { it.lowercase() }
                    .take(MAX_SUGGESTIONS)
            val places = if (words.isEmpty()) MAX_SUGGESTIONS else minOf(MAX_PEOPLE_WITH_LABELS, MAX_SUGGESTIONS - words.size)
            val names =
                people
                    .sortedBy { it.second }
                    .map { it.first }
                    .filter { name -> words.none { it.equals(name, ignoreCase = true) } }
                    .distinctBy { it.lowercase() }
                    .take(places)
            return words + names
        }

        /** How many of a search's words a movie or show matches, and how many of them by its title */
        private class WordRank(
            var words: Int = 0,
            var titleWords: Int = 0,
        )

        /**
         * Movies or shows for a search: by title (the server's own search), then by a tag or
         * genre that has the search as whole words, in the library's words or translated by the
         * Media Insights plugin. "chri" finds no tag. A search of several words (spaces or
         * commas) also looks up each word, and [ranks] gets how many words each one matches,
         * whether by its title (whole words), a tag or a genre, and how many by its title. A
         * person named in the search ([people]) is one word, matched by the movies and shows the
         * person is in. A match of the whole search counts as every word. With [required] words,
         * only movies and shows that match all of them are kept
         */
        private suspend fun moviesOrShows(
            query: String,
            type: BaseItemKind,
            ranks: MutableMap<UUID, WordRank>,
            people: Map<String, SearchPerson>,
            phrases: Set<String>,
            required: Set<String>,
        ): List<BaseItem> =
            coroutineScope {
                val parsed = searchQuery(query, people.keys, phrases)
                val tokens = parsed.tokens.take(MAX_SEARCH_WORDS)
                // With "och" or "eller" every word is needed (see SearchQuery)
                val needed = if (parsed.hasOperators) tokens.mapTo(HashSet()) { it.key } else required
                // One word on its own (and nothing required) is looked up as the whole search only;
                // a person on their own still brings the movies and shows they are in
                val oneWord =
                    tokens.size <= 1 &&
                        needed.isEmpty() &&
                        tokens.none {
                            it.isPerson || releaseYears(it.text) != null || bareYear(it.text) != null || userList(it.text) != null
                        }
                val words = if (oneWord) emptyList() else tokens
                val all = maxOf(1, words.size)
                // Decades written short are looked up in full: "80-talet" as "1980-talet", "70s" as "1970s"
                val labelQuery = queryWords(query).joinToString(" ") { labelForm(it) }
                val plugin = async { mediaInsightsService.searchLabels(labelQuery) }
                val byTitle = async { titleSearch(query.trim(), type) }
                val local = async { localLabels() }
                val translated = plugin.await()
                // Words that are tags, genres or collections show as such right away, before their
                // movies and shows have been fetched
                if (currentSearchText == query) {
                    val localNow = local.await()
                    val named =
                        words
                            .filter { !it.isPerson }
                            .filter { token ->
                                if (releaseYears(token.text) != null || userList(token.text) != null) return@filter true
                                val text = labelForm(token.text)
                                val word = translated?.words?.firstOrNull { it.word.equals(text, ignoreCase = true) }
                                val labels = matching(text, localNow, word?.genres, word?.tags)
                                labels.tags.isNotEmpty() ||
                                    labels.genres.isNotEmpty() ||
                                    word?.collections.orEmpty().isNotEmpty() ||
                                    CollectionNames.libraryNamesShowing(wholeWords(token.text)).isNotEmpty()
                            }.map { it.key }
                    if (named.isNotEmpty()) labelWords.update { it + named }
                }
                val byLabel =
                    async {
                        byLabels(
                            matching(labelQuery, local.await(), translated?.genres, translated?.tags),
                            type,
                        )
                    }
                val perWord =
                    words.map { token ->
                        async {
                            // A required word is looked up more widely, as only its matches are kept
                            val limit = if (token.key in needed) REQUIRED_LIMIT else SEARCH_LIMIT
                            val person = if (token.isPerson) people[token.key] else null
                            val byPerson = person?.let { async { withPerson(it.id, type, limit) } }
                            // "i min lista", "favoriter": the movies or shows in that list, like a tag
                            userList(token.text)?.let { list ->
                                return@async Triple(emptyList(), inUserList(list, type, maxOf(limit, LABEL_LIMIT)), emptyList())
                            }
                            // Release years: the movies or shows of those years, like a tag
                            val years = releaseYears(token.text)
                            if (years != null) {
                                return@async Triple(emptyList(), released(years, type, maxOf(limit, LABEL_LIMIT)), emptyList())
                            }
                            // A full name is only the person. A single word read as a surname is
                            // still searched as a word too, so a common word that is also someone's
                            // surname loses nothing
                            if (person != null && ' ' in token.text.trim()) {
                                Triple(emptyList<BaseItem>(), emptyList<BaseItem>(), byPerson!!.await())
                            } else {
                                val whole = wholeWords(token.text)
                                val titles =
                                    titleSearch(token.text, type, limit).filter { whole.containsMatchIn(it.name.orEmpty()) }
                                val labelText = labelForm(token.text)
                                val found = translated?.words?.firstOrNull { it.word.equals(labelText, ignoreCase = true) }
                                // A century is also a collection named "1800s"
                                val collectionWord = centuryYears(labelText) ?: token.text
                                val collected =
                                    async { inCollections(collectionsNamed(collectionWord, found?.collections.orEmpty()), type) }
                                val labels =
                                    byLabels(
                                        matching(labelText, local.await(), found?.genres, found?.tags),
                                        type,
                                        maxOf(limit, LABEL_LIMIT),
                                    )
                                // A year on its own is also the titles released that year
                                val year = bareYear(token.text)
                                val byYear = if (year != null) released(year..year, type, maxOf(limit, LABEL_LIMIT)) else emptyList()
                                // A collection named by the word counts like a tag
                                Triple(titles, labels + collected.await() + byYear, byPerson?.await().orEmpty())
                            }
                        }
                    }
                val found = LinkedHashMap<UUID, BaseItem>()
                // Which words each one matches: any way, and by its title
                val wordHits = HashMap<UUID, Pair<MutableSet<Int>, MutableSet<Int>>>()

                fun hits(id: UUID) = wordHits.getOrPut(id) { HashSet<Int>() to HashSet() }

                // Which named people each one has
                val personHits = HashMap<UUID, MutableSet<Int>>()
                val everyWord = words.indices.toSet()

                fun rank(id: UUID) = ranks.getOrPut(id) { WordRank() }
                byTitle.await().forEach {
                    found.putIfAbsent(it.id, it)
                    rank(it.id).apply {
                        this.words = all
                        titleWords = all
                    }
                    hits(it.id).first.addAll(everyWord)
                }
                val phraseByLabel = byLabel.await()
                phraseByLabel.forEach {
                    found.putIfAbsent(it.id, it)
                    rank(it.id).words = all
                    hits(it.id).first.addAll(everyWord)
                }
                val tagged = HashSet<String>()
                if (phraseByLabel.isNotEmpty()) {
                    tagged.addAll(words.filter { !it.isPerson }.map { it.text }.ifEmpty { listOf(query.trim()) })
                }
                perWord.awaitAll().forEachIndexed { n, (titles, labels, credited) ->
                    if (labels.isNotEmpty() && !words[n].isPerson) tagged.add(words[n].text)
                    titles.forEach {
                        found.putIfAbsent(it.id, it)
                        hits(it.id).apply {
                            first.add(n)
                            // A surname word in a title doesn't rank above the person's own titles
                            if (!words[n].isPerson) second.add(n)
                        }
                    }
                    labels.forEach {
                        found.putIfAbsent(it.id, it)
                        hits(it.id).first.add(n)
                    }
                    credited.forEach {
                        found.putIfAbsent(it.id, it)
                        hits(it.id).first.add(n)
                        personHits.getOrPut(it.id) { HashSet() }.add(n)
                    }
                }
                wordHits.forEach { (id, hits) ->
                    rank(id).apply {
                        this.words = maxOf(this.words, hits.first.size)
                        titleWords = maxOf(titleWords, hits.second.size)
                    }
                }
                if (tagged.isNotEmpty() && currentSearchText == query) {
                    labelWords.update { it + tagged.map { word -> word.lowercase() } }
                }
                // The people of the search each one has, shown on its card
                val personWords = words.indices.filter { words[it].isPerson }
                if (personWords.isNotEmpty() && currentSearchText == query) {
                    val withPeople =
                        personHits
                            .mapValues { (_, hits) -> personWords.filter { it in hits }.mapNotNull { people[words[it].key] } }
                            .filterValues { it.isNotEmpty() }
                    itemPeople.update { it + withPeople }
                }
                // Each group needs one of its words: with "och"/"eller", every group of the search;
                // otherwise each required word on its own
                val mustMatch =
                    if (parsed.hasOperators) {
                        parsed
                            .neededGroups(optionalWords.value, required)
                            .map { group -> group.mapNotNull { t -> words.indexOfFirst { it.key == t.key }.takeIf { it >= 0 } } }
                            .filter { it.isNotEmpty() }
                    } else {
                        words.indices.filter { words[it].key in required }.map { listOf(it) }
                    }
                if (mustMatch.isEmpty()) {
                    found.values.toList()
                } else {
                    found.values.filter { item ->
                        val hits = wordHits[item.id]?.first.orEmpty()
                        mustMatch.all { group -> group.any { it in hits } }
                    }
                }
            }

        /** Movies or shows a person is in */
        private suspend fun withPerson(
            personId: UUID,
            type: BaseItemKind,
            limit: Int,
        ): List<BaseItem> =
            api.libraryApi
                .getItems(
                    GetItemsRequest(
                        personIds = listOf(personId),
                        recursive = true,
                        includeItemTypes = listOf(type),
                        fields = SlimItemFields,
                        limit = limit,
                        enableTotalRecordCount = false,
                    ),
                ).toBaseItems(api, false)

        /**
         * Episodes when a search of several words found none as a whole: each word looked up in the
         * titles on its own (whole words), and [ranks] gets how many words each episode matches
         */
        private suspend fun episodesByWords(
            query: String,
            ranks: MutableMap<UUID, WordRank>,
        ): List<BaseItem> =
            coroutineScope {
                val words = searchWords(query)
                if (words.isEmpty()) return@coroutineScope emptyList()
                val found = LinkedHashMap<UUID, BaseItem>()
                words
                    .map { word ->
                        async {
                            val whole = wholeWords(word)
                            titleSearch(word, BaseItemKind.EPISODE).filter { whole.containsMatchIn(it.name.orEmpty()) }
                        }
                    }.awaitAll()
                    .forEach { matches ->
                        matches.forEach {
                            found.putIfAbsent(it.id, it)
                            ranks.getOrPut(it.id) { WordRank() }.apply {
                                this.words++
                                titleWords++
                            }
                        }
                    }
                found.values.toList()
            }

        /**
         * Episodes a person named in the search is in as a guest star (not episodes of a series
         * the person is in the cast of); [ranks] gets one
         * word for each such person in an episode
         */
        private suspend fun episodesWithPeople(
            query: String,
            people: Map<String, SearchPerson>,
            phrases: Set<String>,
            ranks: MutableMap<UUID, WordRank>,
        ): List<BaseItem> =
            coroutineScope {
                val named = searchTokens(query, people.keys, phrases).filter { it.isPerson }.mapNotNull { people[it.key] }
                if (named.isEmpty()) return@coroutineScope emptyList()
                val found = LinkedHashMap<UUID, BaseItem>()
                val withPeople = HashMap<UUID, MutableList<SearchPerson>>()
                named
                    .map { person ->
                        async {
                            // As on person pages: a person in a series' own cast is not listed by
                            // that series' episodes, only by episodes of other series (guest roles)
                            val ownSeries = async { withPerson(person.id, BaseItemKind.SERIES, REQUIRED_LIMIT).mapTo(HashSet()) { it.id } }
                            val episodes = withPerson(person.id, BaseItemKind.EPISODE, SEARCH_LIMIT)
                            val cast = ownSeries.await()
                            person to episodes.filter { it.data.seriesId !in cast }
                        }
                    }.awaitAll()
                    .forEach { (person, episodes) ->
                        episodes.forEach {
                            found.putIfAbsent(it.id, it)
                            ranks.getOrPut(it.id) { WordRank() }.words++
                            withPeople.getOrPut(it.id) { ArrayList() }.add(person)
                        }
                    }
                // The people of the search each episode has, shown on its card
                if (withPeople.isNotEmpty() && currentSearchText == query) itemPeople.update { it + withPeople }
                found.values.toList()
            }

        /**
         * The episodes that match every required word of the search: a word in the episode's
         * title (whole words), a person in the episode's credits
         */
        private suspend fun requiredEpisodes(
            episodes: List<BaseItem>,
            query: String,
            people: Map<String, SearchPerson>,
            phrases: Set<String>,
            required: Set<String>,
        ): List<BaseItem> {
            // Like movies and shows: with "och"/"eller" every group needs one of its words, otherwise
            // each required word
            val parsed = searchQuery(query, people.keys, phrases)
            val groups =
                if (parsed.hasOperators) {
                    parsed.neededGroups(optionalWords.value, required)
                } else {
                    parsed.tokens.filter { it.key in required }.map { listOf(it) }
                }
            var kept = episodes
            for (group in groups) {
                if (kept.isEmpty()) break
                val matching = HashSet<UUID>()
                for (token in group) {
                    val person = if (token.isPerson) people[token.key] else null
                    if (person != null) {
                        val ids = withPerson(person.id, BaseItemKind.EPISODE, REQUIRED_LIMIT).mapTo(HashSet()) { it.id }
                        kept.filter { it.id in ids }.mapTo(matching) { it.id }
                    } else if (userList(token.text) != null) {
                        val ids = inUserList(userList(token.text)!!, BaseItemKind.EPISODE, REQUIRED_LIMIT).mapTo(HashSet()) { it.id }
                        kept.filter { it.id in ids }.mapTo(matching) { it.id }
                    } else {
                        val years = releaseYears(token.text)
                        if (years != null) {
                            kept
                                .filter { (it.data.productionYear ?: it.data.premiereDate?.year) in years }
                                .mapTo(matching) { it.id }
                        } else {
                            val whole = wholeWords(token.text)
                            val year = bareYear(token.text)
                            kept
                                .filter {
                                    whole.containsMatchIn(it.name.orEmpty()) ||
                                        (year != null && (it.data.productionYear ?: it.data.premiereDate?.year) == year)
                                }.mapTo(matching) { it.id }
                        }
                    }
                }
                kept = kept.filter { it.id in matching }
            }
            return kept
        }

        // Collections by the word that names them, and the movies and shows in each collection
        private val collectionLookups = HashMap<String, List<BaseItem>>()
        private val collectionContents = HashMap<Pair<UUID, BaseItemKind>, List<BaseItem>>()
        private val collectionMutex = Mutex()

        /**
         * The library's collections with [word] as whole words in their name, and those named
         * [names] (library names whose translation holds the word, from Media Insights)
         */
        private suspend fun collectionsNamed(
            word: String,
            names: List<String> = emptyList(),
        ): List<BaseItem> {
            val key = (listOf(word) + names.sorted()).joinToString("|").lowercase()
            collectionMutex.withLock { collectionLookups[key] }?.let { return it }
            val found =
                try {
                    val whole = wholeWords(word)
                    // Only names that hold the whole word or phrase, in the library's name or the
                    // shown (translated) one: the plugin's names for a phrase match any of its
                    // words ("winter sports" also brought "Summer sports")
                    val byName =
                        (names + CollectionNames.libraryNamesShowing(whole))
                            .distinctBy { it.lowercase() }
                            .filter { whole.containsMatchIn(it) || whole.containsMatchIn(CollectionNames.shown(it).orEmpty()) }
                            .take(MAX_COLLECTIONS_PER_WORD)
                            .flatMap { name ->
                                titleSearch(name, BaseItemKind.BOX_SET, COLLECTION_LOOKUP_LIMIT)
                                    .filter { it.data.name.equals(name, ignoreCase = true) }
                            }
                    (
                        byName +
                            titleSearch(word, BaseItemKind.BOX_SET, COLLECTION_LOOKUP_LIMIT)
                                .filter { whole.containsMatchIn(it.data.name.orEmpty()) }
                    ).distinctBy { it.id }
                        .take(MAX_COLLECTIONS_PER_WORD)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not look up collections for the search")
                    emptyList()
                }
            collectionMutex.withLock { collectionLookups[key] = found }
            return found
        }

        /** The movies or shows (by [type]) in these collections */
        private suspend fun inCollections(
            collections: List<BaseItem>,
            type: BaseItemKind,
        ): List<BaseItem> =
            coroutineScope {
                collections
                    .map { collection ->
                        async {
                            val key = collection.id to type
                            collectionMutex.withLock { collectionContents[key] }
                                ?: api.libraryApi
                                    .getItems(
                                        GetItemsRequest(
                                            parentId = collection.id,
                                            includeItemTypes = listOf(type),
                                            fields = SlimItemFields,
                                            limit = REQUIRED_LIMIT,
                                            enableTotalRecordCount = false,
                                        ),
                                    ).toBaseItems(api, false)
                                    .also { contents -> collectionMutex.withLock { collectionContents[key] = contents } }
                        }
                    }.awaitAll()
                    .flatten()
                    .distinctBy { it.id }
            }

        private suspend fun titleSearch(
            text: String,
            type: BaseItemKind,
            limit: Int = SEARCH_LIMIT,
        ): List<BaseItem> =
            api.libraryApi
                .getItems(
                    GetItemsRequest(
                        searchTerm = text,
                        recursive = true,
                        includeItemTypes = listOf(type),
                        fields = SlimItemFields,
                        limit = limit,
                        enableTotalRecordCount = false,
                    ),
                ).toBaseItems(api, false)

        private suspend fun localLabels(): Labels? =
            try {
                labels()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Could not read the library's tags and genres")
                null
            }

        // Genres, tags and people in the app's language for the voice button's hint, asked from
        // the Media Insights plugin's suggestions once (see exampleSearch)
        @Volatile
        private var hintWords: List<String>? = null

        // People in the most titles, for the hint's names (see exampleSearch)
        @Volatile
        private var hintPeople: List<String> = emptyList()

        // The examples and people found last time, kept on disk for 25 days per server user and
        // language, so the hint has real examples straight away
        private fun hintFile(): File? {
            val userId = serverRepository.currentUser?.id ?: return null
            return File(context.filesDir, "search_hints_${userId}_${Locale.getDefault().language}.txt")
        }

        /** Reads the saved examples; true when they are still fresh (less than 25 days old) */
        private fun readSavedHints(): Boolean {
            val file = hintFile()?.takeIf { it.exists() } ?: return false
            return try {
                val lines = file.readLines()
                val at = lines.firstOrNull()?.toLongOrNull() ?: return false
                hintExamples =
                    lines.filter { it.startsWith("E\t") }.mapNotNull { line ->
                        line.split('\t').takeIf { it.size == 3 }?.let { HintExample(it[2], it[1]) }
                    }
                helpFixed =
                    lines.filter { it.startsWith("F\t") }.mapNotNull { line ->
                        line.split('\t').takeIf { it.size == 3 }?.let { HintExample(it[2], it[1]) }
                    }
                hintPeople = lines.filter { it.startsWith("P\t") }.map { it.substring(2) }
                // Saved by an older version, without the help's examples: made again
                val current = "V\t$HINT_FILE_VERSION" in lines
                current && System.currentTimeMillis() - at < HINT_KEEP_MS && hintExamples.isNotEmpty()
            } catch (ex: Exception) {
                Timber.w(ex, "Could not read the saved search hints")
                false
            }
        }

        private fun saveHints() {
            val file = hintFile() ?: return
            try {
                val lines =
                    listOf(System.currentTimeMillis().toString(), "V\t$HINT_FILE_VERSION") +
                        hintExamples.map { "E\t${it.note}\t${it.text}" } +
                        helpFixed.map { "F\t${it.note}\t${it.text}" } +
                        hintPeople.map { "P\t$it" }
                file.writeText(lines.joinToString("\n"))
            } catch (ex: Exception) {
                Timber.w(ex, "Could not save the search hints")
            }
        }

        private suspend fun loadHintWords() {
            if (hintWords != null) return
            // Saved less than 25 days ago: used as they are. Older ones are shown while new ones
            // are made
            if (readSavedHints()) {
                hintWords = emptyList()
                return
            }
            // Made a while after start, when the app's own first requests are done
            delay(HINT_START_DELAY_MS)
            // People: those in the most titles whose names start with a few letters (the plugin),
            // else the app's own list of people in two or more titles, most titles first
            val letters = HINT_PREFIXES.toList().shuffled().take(HINT_PREFIX_COUNT)
            val fromPlugin =
                coroutineScope {
                    letters.map { async { mediaInsightsService.searchPeopleNames(it.toString(), HINT_TOP_PER_PREFIX) } }.awaitAll()
                }
            hintPeople =
                if (fromPlugin.any { it != null }) {
                    fromPlugin.flatMap { it.orEmpty() }
                } else {
                    frequentPeopleService
                        .current()
                        .sortedByDescending { it.movies + it.series }
                        .take(HINT_PEOPLE_FALLBACK)
                        .map { it.name }
                }.filter { it.trim().contains(' ') }.distinct()
            val suggested =
                coroutineScope {
                    HINT_PREFIXES
                        .toList()
                        .shuffled()
                        .take(HINT_PREFIX_COUNT)
                        .map { async { mediaInsightsService.suggest(it.toString(), MAX_SUGGESTIONS, appLanguageOnly = true) } }
                        .awaitAll()
                }
            val local = localLabels()
            val english = Locale.getDefault().language == "en"
            // The library's own names, which are mostly English: not examples in another language
            val libraryNames =
                if (english) emptySet() else (local?.tags.orEmpty() + local?.genres.orEmpty()).mapTo(HashSet()) { it.lowercase() }
            val blocked = Words.hintBlocklist.map { wholeWords(it) }

            fun usable(word: String) =
                word.length <= HINT_LABEL_MAX &&
                    word.count { c -> c == ' ' } <= 1 &&
                    word.none(Char::isDigit) &&
                    word.lowercase() !in libraryNames &&
                    blocked.none { it.containsMatchIn(word) }
            // The plugin lists the words with the most titles first: only the top ones of each
            // start letter, so the examples are well-used genres and tags. Without the plugin, the
            // library's own names, only when the app is in English
            val words =
                if (suggested.any { it != null }) {
                    suggested.flatMap { list -> list.orEmpty().filter(::usable).take(HINT_TOP_PER_PREFIX) }
                } else if (english) {
                    (local?.genres.orEmpty() + local?.tags.orEmpty()).filter(::usable).shuffled().take(HINT_FALLBACK_WORDS)
                } else {
                    emptyList()
                }.distinctBy { it.lowercase() }
            hintWords = words
            // Only examples that find something: each is searched once for movies and shows
            val candidates = List(HINT_CANDIDATES) { exampleOf(words, hintPeople) }.filterNotNull().distinctBy { it.text }
            // One at a time, so the server isn't busy with them when the user searches
            val found = candidates.filter { findsSomething(it.text) }
            // The app's own examples for the help, with a person and a collection of the library,
            // tried the same way
            val surname = hintPeople.randomOrNull()?.trim()?.substringAfterLast(' ')
            val fixed =
                context.resources.getStringArray(R.array.search_help_examples).mapNotNull { row ->
                    val search = row.substringBefore('|')
                    when {
                        "[collection]" in search -> {
                            personInCollection(search)?.let { (person, collection) ->
                                search.replace("[person]", person).replace("[collection]", collection)
                            }
                        }

                        "[person]" in search -> {
                            surname?.let { search.replace("[person]", it) }
                        }

                        else -> {
                            search
                        }
                    }?.let { HintExample(it, row.substringAfter('|')) }
                }
            val fixedFound = fixed.filter { findsSomething(it.text) }
            if (found.isNotEmpty() || fixedFound.isNotEmpty()) {
                hintExamples = found
                helpFixed = fixedFound
                saveHints()
            }
            Timber.d("Search hints: %d of %d examples find something", found.size + fixedFound.size, candidates.size + fixed.size)
        }

        /**
         * A person and a collection for [template] ("[person] i [collection]") that finds
         * something: a collection with no collections in it, named in the app's language (without
         * its emoji), and the actor in most of its titles. Null when none is found in a few tries
         */
        private suspend fun personInCollection(template: String): Pair<String, String>? =
            try {
                val english = Locale.getDefault().language == "en"
                val translated = CollectionNames.translated().mapTo(HashSet()) { it.lowercase() }
                api.libraryApi
                    .getItems(
                        GetItemsRequest(
                            includeItemTypes = listOf(BaseItemKind.BOX_SET),
                            recursive = true,
                            enableTotalRecordCount = false,
                        ),
                    ).content.items
                    .shuffled()
                    .asSequence()
                    .mapNotNull { set ->
                        val shown = CollectionNames.shown(set.name) ?: return@mapNotNull null
                        // Only names in the app's language
                        if (!english && shown.lowercase() !in translated) return@mapNotNull null
                        val name = withoutEmoji(shown)
                        val usable = name.isNotEmpty() && name.length <= HINT_LABEL_MAX && '·' !in name && name.none(Char::isDigit)
                        if (usable) set to name else null
                    }.take(HINT_COLLECTION_TRIES)
                    .toList()
                    .firstNotNullOfOrNull { (set, name) ->
                        val inside =
                            api.libraryApi
                                .getItems(
                                    GetItemsRequest(
                                        parentId = set.id,
                                        fields = listOf(ItemFields.PEOPLE),
                                        enableTotalRecordCount = false,
                                    ),
                                ).content.items
                        // A collection of collections isn't an example
                        if (inside.isEmpty() || inside.any { it.type == BaseItemKind.BOX_SET }) return@firstNotNullOfOrNull null
                        val person =
                            inside
                                .flatMap { it.people.orEmpty() }
                                .filter { it.type == PersonKind.ACTOR }
                                .mapNotNull { it.name?.trim() }
                                .filter { it.contains(' ') }
                                .groupingBy { it }
                                .eachCount()
                                .maxByOrNull { it.value }
                                ?.key ?: return@firstNotNullOfOrNull null
                        val text = template.replace("[person]", person).replace("[collection]", name)
                        if (findsSomething(text)) person to name else null
                    }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Could not find a person in a collection for the help")
                null
            }

        // Example searches known to find something (see loadHintWords)
        @Volatile
        private var hintExamples: List<HintExample> = emptyList()

        // The app's own help examples that find something in this library (see loadHintWords)
        @Volatile
        private var helpFixed: List<HintExample> = emptyList()

        /** Whether [example] finds any movie or show, as the search would */
        private suspend fun findsSomething(example: String): Boolean =
            try {
                // "serier med hästar": only the shows, for "hästar"
                val typed = typeFilter(example, libraryNamesAtStart(example))
                val text = typed?.second ?: example
                val people = peopleIn(text)
                val phrases = phrasesIn(text)
                listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)
                    .filter { typed == null || it in typed.first }
                    .any { type -> moviesOrShows(text, type, HashMap(), people, phrases, emptySet()).isNotEmpty() }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                Timber.w(ex, "Could not try a search example")
                false
            }

        /**
         * An example search for the hint beside the voice button, from the library's own genres,
         * tags and people in the app's language (Media Insights' translations): "drama or
         * thriller", "space and robots", "comedy released in the 80s", or one word. Without the
         * plugin, the library's own names are used only when the app is in English (they mostly
         * are); otherwise null, and the panel uses the app's own examples
         */
        fun exampleSearch(): String? = hintExamples.randomOrNull()?.text

        /** The example searches known to find something, each with a short note on what it shows */
        fun triedExamples(): List<HintExample> = hintExamples

        /** One random example search from [words] (genres and tags) and [people], or null */
        private fun exampleOf(
            words: List<String>,
            people: List<String>,
        ): HintExample? {
            if (words.isEmpty() && people.isEmpty()) return null
            val decade = listOf(7, 8, 9).random()

            fun example(
                note: Int,
                text: Int,
                vararg args: Any,
            ) = HintExample(context.getString(text, *args), context.getString(note))
            val kinds =
                buildList<() -> HintExample> {
                    // People always with something more (voice search hears a lone name badly):
                    // a last name with a decade, and a whole name with a genre or tag
                    if (people.isNotEmpty()) {
                        add {
                            val surname = people.random().trim().substringAfterLast(' ')
                            example(R.string.search_note_person_decade, R.string.search_hint_person_decade, surname, decade)
                        }
                        if (words.isNotEmpty()) {
                            add { example(R.string.search_note_person_and, R.string.search_hint_and, people.random(), words.random()) }
                        }
                    }
                    if (words.size >= 2) {
                        add {
                            words.shuffled().take(2).let { example(R.string.search_note_or, R.string.search_hint_or, it[0], it[1]) }
                        }
                        add {
                            words.shuffled().take(2).let { example(R.string.search_note_and, R.string.search_hint_and, it[0], it[1]) }
                        }
                    }
                    if (words.isNotEmpty()) {
                        add { example(R.string.search_note_released, R.string.search_hint_released, words.random(), decade) }
                        add { example(R.string.search_note_set_in, R.string.search_hint_set_in, words.random(), decade) }
                    }
                }
            return kinds.random().invoke()
        }

        /** The app's own help examples that find something here, a person and collection filled in */
        fun helpExamples(): List<HintExample> = helpFixed

        /**
         * The library's tag, genre and collection names of two words or more that [query] starts
         * with (lower case), so "Filmer om film" or "film noir" isn't read as a type word
         */
        fun libraryNamesAtStart(query: String): Set<String> {
            val text = queryWords(query).joinToString(" ").lowercase()
            val known = labels
            return (known?.tags.orEmpty() + known?.genres.orEmpty() + CollectionNames.allShown())
                .map { queryWords(it).joinToString(" ").lowercase() }
                .filterTo(HashSet()) { ' ' in it && (text == it || text.startsWith("$it ")) }
        }

        /**
         * Whether the library has a tag or genre named exactly [text] (any case). Only once the
         * tags and genres have been read (at the start); until then false
         */
        fun isLibraryLabel(text: String): Boolean {
            val known = labels ?: return false
            return known.tags.any { it.equals(text, ignoreCase = true) } || known.genres.any { it.equals(text, ignoreCase = true) }
        }

        /** The library's tags and genres with [text] as whole words, plus the plugin's translated matches */
        private fun matching(
            text: String,
            local: Labels?,
            genres: List<String>?,
            tags: List<String>?,
        ): Labels {
            if (text.isBlank()) return Labels(emptyList(), emptyList())
            // A century is tagged both ways: "19th century" and "1800s"
            val forms = listOfNotNull(wholeWords(text), centuryYears(text)?.let { wholeWords(it) })

            fun matches(label: String) = forms.any { it.containsMatchIn(label) }
            return Labels(
                tags = (local?.tags.orEmpty().filter(::matches) + tags.orEmpty()).distinct(),
                genres = (local?.genres.orEmpty().filter(::matches) + genres.orEmpty()).distinct(),
            )
        }

        /** The movies or shows (by [type]) released in [years], newest first */
        private suspend fun released(
            years: IntRange,
            type: BaseItemKind,
            limit: Int,
        ): List<BaseItem> =
            api.libraryApi
                .getItems(
                    GetItemsRequest(
                        recursive = true,
                        includeItemTypes = listOf(type),
                        years = years.toList(),
                        fields = SlimItemFields,
                        sortBy = listOf(ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME),
                        sortOrder = listOf(SortOrder.DESCENDING, SortOrder.ASCENDING),
                        limit = limit,
                        enableTotalRecordCount = false,
                    ),
                ).toBaseItems(api, false)

        /** The movies, shows or episodes in the user's watchlist playlist or favourites */
        private suspend fun inUserList(
            list: UserList,
            type: BaseItemKind,
            limit: Int,
        ): List<BaseItem> =
            when (list) {
                UserList.FAVORITES -> {
                    api.libraryApi
                        .getItems(
                            GetItemsRequest(
                                recursive = true,
                                includeItemTypes = listOf(type),
                                isFavorite = true,
                                fields = SlimItemFields,
                                sortBy = listOf(ItemSortBy.SORT_NAME),
                                limit = limit,
                                enableTotalRecordCount = false,
                            ),
                        ).toBaseItems(api, false)
                }

                UserList.WATCHLIST -> {
                    watchlistItems().filter { it.type == type }.take(limit)
                }
            }

        // The watchlist playlist's items, fetched once a minute at most (each row asks for them)
        @Volatile
        private var watchlistCache: Pair<Long, List<BaseItem>>? = null

        private suspend fun watchlistItems(): List<BaseItem> {
            watchlistCache?.let { (at, items) -> if (System.currentTimeMillis() - at < WATCHLIST_CACHE_MS) return items }
            val userId = serverRepository.currentUser?.id ?: return emptyList()
            val name =
                appPreferences.data
                    .first()
                    .homePagePreferences.watchlistPlaylist
                    .ifBlank { WATCHLIST_DEFAULT_NAME }
            val playlist =
                playlistCreator
                    .getServerPlaylists(name, null)
                    .firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return emptyList()
            val items =
                api.playlistApi
                    .getPlaylistItems(GetPlaylistItemsRequest(playlistId = playlist.id, userId = userId, fields = SlimItemFields))
                    .content.items
                    .map { BaseItem(it) }
            watchlistCache = System.currentTimeMillis() to items
            return items
        }

        /** Movies or shows with one of these tags or genres */
        private suspend fun byLabels(
            labels: Labels,
            type: BaseItemKind,
            limit: Int = LABEL_LIMIT,
        ): List<BaseItem> {
            fun request() =
                GetItemsRequest(
                    recursive = true,
                    includeItemTypes = listOf(type),
                    fields = SlimItemFields,
                    sortBy = listOf(ItemSortBy.SORT_NAME),
                    limit = limit,
                    enableTotalRecordCount = false,
                )
            val byTag =
                if (labels.tags.isEmpty()) {
                    emptyList()
                } else {
                    api.libraryApi.getItems(request().copy(tags = labels.tags)).toBaseItems(api, false)
                }
            val byGenre =
                if (labels.genres.isEmpty()) {
                    emptyList()
                } else {
                    api.libraryApi.getItems(request().copy(genres = labels.genres)).toBaseItems(api, false)
                }
            return (byTag + byGenre).distinctBy { it.id }
        }

        private fun searchCombined(query: String): Job =
            viewModelScope.launch(ExceptionHandler() + WholphinDispatchers.IO) {
                try {
                    Timber.v("Starting searchCombined")
                    val request =
                        GetItemsRequest(
                            searchTerm = query,
                            recursive = true,
                            includeItemTypes = state.value.includedSearchableTypes,
                            // How many titles each person has (see libraryAppearances)
                            fields = SlimItemFields + ItemFields.ITEM_COUNTS,
                            limit = SEARCH_LIMIT,
                        )

                    val result = api.libraryApi.getItems(request).content
                    val items =
                        result.items.map {
                            BaseItem(it, false)
                        }
                    // Closest matches first. Among people who match equally closely, the ones with
                    // the most movies and shows in the library come first
                    val sorted =
                        items.sortedWith(
                            compareBy<BaseItem> { SearchRelevance.score(it, query) }
                                .thenByDescending { it.libraryAppearances },
                        )
                    Timber.v("searchCombined complete %s results", sorted.size)
                    _state.update { it.copy(combinedResults = SearchResult.Success(sorted)) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Exception in combined search")
                    _state.update { it.copy(combinedResults = SearchResult.Error(ex)) }
                }
            }

        fun setCombinedResults(enabled: Boolean) {
            viewModelScope.launchIO {
                appPreferences.updateData {
                    it.updateSearchPreferences {
                        combinedSearchResults = enabled
                    }
                }
            }
        }

        fun setVoiceSearchButtonVisible(visible: Boolean) {
            viewModelScope.launchIO {
                appPreferences.updateData {
                    it.updateSearchPreferences {
                        showVoiceSearchButton = visible
                    }
                }
            }
        }

        /**
         * Remember [query] as the newest recent search, keeping at most [MAX_RECENT_SEARCHES]
         */
        fun addRecentSearch(query: String) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return
            viewModelScope.launchIO {
                appPreferences.updateData {
                    it.updateSearchPreferences {
                        val recent =
                            (listOf(trimmed) + recentSearchesList.filterNot { it.equals(trimmed, ignoreCase = true) })
                                .take(MAX_RECENT_SEARCHES)
                        clearRecentSearches()
                        addAllRecentSearches(recent)
                    }
                }
            }
        }

        /**
         * The image of a collection's card, as on the Collections page: the backdrop picked for it in
         * the saved collection tree
         */
        suspend fun collectionImageUrl(
            collectionId: UUID,
            widthPx: Int,
        ): String? =
            try {
                collectionTreeService.entry(collectionId)?.backdropItem?.let { backdrop ->
                    imageUrlService.getItemImageUrl(
                        itemId = backdrop.id,
                        itemType = backdrop.type,
                        seriesId = null,
                        useSeriesForPrimary = true,
                        imageType = ImageType.BACKDROP,
                        imageTags = backdrop.imageTags.orEmpty(),
                        fillWidth = widthPx,
                        backdropTags = backdrop.backdropImageTags.orEmpty(),
                    )
                }
            } catch (ex: Exception) {
                Timber.e(ex, "Error finding the image for collection %s", collectionId)
                null
            }

        fun removeRecentSearch(query: String) {
            viewModelScope.launchIO {
                appPreferences.updateData {
                    it.updateSearchPreferences {
                        val recent = recentSearchesList.filterNot { it == query }
                        clearRecentSearches()
                        addAllRecentSearches(recent)
                    }
                }
            }
        }

        fun clearRecentSearches() {
            viewModelScope.launchIO {
                appPreferences.updateData {
                    it.updateSearchPreferences { clearRecentSearches() }
                }
            }
        }

        private fun searchSeerr(query: String): Job =
            viewModelScope.launchIO {
                if (seerrActive.first() && state.value.discoverEnabled) {
                    _state.update { it.copy(seerrResults = SearchResult.Searching) }
                    val results =
                        seerrService
                            .search(query)
                            .map { seerrService.createDiscoverItem(it) }
                            .filter { it.type == SeerrItemType.MOVIE || it.type == SeerrItemType.TV }
                    _state.update { it.copy(seerrResults = SearchResult.SuccessSeerr(results)) }
                }
            }

        init {
            addCloseable(voiceInputManager)
            // Collections shown with their names in the app's language
            mediaInsightsService.refreshCollectionNames()
            // The library's tags and genres, so the first search doesn't wait for them, and words
            // for the voice button's hint
            viewModelScope.launch { localLabels() }
            viewModelScope.launchIO { loadHintWords() }
        }

        override fun navigateTo(destination: Destination) {
            navigationManager.navigateTo(destination)
        }

        override fun canDelete(
            item: BaseItem,
            appPreferences: AppPreferences,
        ): Boolean = mediaManagementService.canDelete(item, appPreferences)

        override fun deleteItem(
            index: Int,
            item: BaseItem,
        ) {
            deleteItem(context, mediaManagementService, item) {
                viewModelScope.launchDefault {
                    refreshItem(item.id)
                }
            }
        }

        private suspend fun refreshItem(itemId: UUID) {
            // Kept searches may show the item as it was
            clearResultCache()
            try {
                val position = position.value
                val searchResult =
                    if (combinedMode) {
                        state.value.combinedResults
                    } else {
                        state.value.includedSearchableTypes.getOrNull(position.row)?.let {
                            state.value.results[it]
                        }
                    } ?: return
                val items = (searchResult as? SearchResult.Success)?.items ?: return

                Timber.v("Item refresh: position=%s", position)
                val item = items.getOrNull(position.column)
                // Exact item deleted (eg a movie) or deleted item was within the series
                if (item != null && item.id == itemId) {
                    val newItem =
                        api.libraryApi
                            .getItem(item.id)
                            .content
                            .let { BaseItem(it) }
                    val newList =
                        SearchResult.Success(
                            items.toMutableList().apply {
                                set(position.column, newItem)
                            },
                        )
                    if (combinedMode) {
                        _state.update {
                            it.copy(
                                combinedResults = newList,
                            )
                        }
                    } else {
                        state.value.includedSearchableTypes.getOrNull(position.row)?.let { type ->
                            state.value.results[type] = newList
                        }
                    }
                }
            } catch (ex: Exception) {
                Timber.e(ex, "Error refreshing item %s", itemId)
                showToast(context, "Error refreshing")
            }
        }

        override fun setWatched(
            position: Int,
            itemId: UUID,
            played: Boolean,
        ) {
            viewModelScope.launch(ExceptionHandler() + WholphinDispatchers.IO) {
                favoriteWatchManager.trySetWatched(itemId, played)
                refreshItem(itemId)
            }
        }

        override fun setFavorite(
            position: Int,
            itemId: UUID,
            favorite: Boolean,
        ) {
            viewModelScope.launch(ExceptionHandler() + WholphinDispatchers.IO) {
                favoriteWatchManager.trySetFavorite(itemId, favorite)
                refreshItem(itemId)
            }
        }

        override fun isAdministrator(): Boolean = serverRepository.currentUserDto?.policy?.isAdministrator == true

        override fun sendReportFor(itemId: UUID) = serverReportService.sendMediaReportFor(itemId)

        fun fetchProgramForDialog(programId: UUID) {
            _programDialogState.update { it.copy(loading = DataLoadingState.Loading) }
            viewModelScope.launchDefault {
                try {
                    val result = liveTvService.fetchProgramForDialog(programId)
                    _programDialogState.update { it.copy(loading = DataLoadingState.Success(result)) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Error fetching program $programId")
                    _programDialogState.update { it.copy(loading = DataLoadingState.Error(ex)) }
                }
            }
        }

        fun cancelRecording(
            series: Boolean,
            timerId: String?,
        ) {
            viewModelScope.launchIO(ExceptionHandler(autoToast = true)) {
                try {
                    val result = liveTvService.cancelRecording(series, timerId)
                    // TODO update program card?
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Error canceling timer %s, series=%s", timerId, series)
                    showToast(context, "Error: ${ex.localizedMessage}")
                }
            }
        }

        fun record(
            programId: UUID,
            series: Boolean,
        ) {
            viewModelScope.launchIO {
                try {
                    liveTvService.record(programId, series)
                    // TODO update program card?
                    refreshItem(programId)
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Error recording %s, series=%s", programId, series)
                    showToast(context, "Error: ${ex.localizedMessage}")
                }
            }
        }

        fun onClickExcludeSearchableType(type: BaseItemKind) {
            viewModelScope.launchIO {
                try {
                    val state = state.value
                    val updateSearch: Boolean
                    val newExcludes =
                        state.excludedSearchableTypes.toMutableList().apply {
                            if (type in this) {
                                updateSearch = true
                                remove(type)
                            } else {
                                // If combined, need to update, otherwise just hide the newly excluded results
                                updateSearch = combinedMode
                                add(type)
                            }
                        }
                    Timber.v("newExcludes=%s", newExcludes)
                    serverRepository.currentUser?.id?.let { userId ->
                        keyValueService.save(userId, EXCLUDED_SEARCHABLE_TYPES_KEY, newExcludes)
                    }
                    val searchableTypes = determineSearchableTypes(newExcludes)
                    _state.update {
                        it.copy(
                            includedSearchableTypes = searchableTypes,
                            excludedSearchableTypes = newExcludes,
                        )
                    }
                    if (updateSearch && currentQuery.isNotNullOrBlank()) {
                        Timber.d("Need to update search")
                        search(currentQuery, combinedMode, true)
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Exception toggling %s", type)
                    showToast(context, "An error occurred: ${ex.localizedMessage}")
                }
            }
        }

        fun onClickExcludeDiscover() {
            viewModelScope.launchIO {
                try {
                    val newIncludeDiscover = state.value.discoverEnabled.not()
                    Timber.v("newIncludeDiscover=%s", newIncludeDiscover)
                    serverRepository.currentUser?.id?.let { userId ->
                        keyValueService.save(userId, INCLUDE_DISCOVER_KEY, newIncludeDiscover)
                    }
                    _state.update {
                        it.copy(
                            discoverEnabled = newIncludeDiscover,
                        )
                    }
                    if (newIncludeDiscover) {
                        currentQuery?.takeIf { it.isNotNullOrBlank() }?.let { query ->
                            searchSeerr(query)
                        }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Exception discover")
                    showToast(context, "An error occurred: ${ex.localizedMessage}")
                }
            }
        }

        companion object {
            private const val EXCLUDED_SEARCHABLE_TYPES_KEY = "excludedSearchableTypes"
            private const val INCLUDE_DISCOVER_KEY = "searchIncludeDiscover"
        }
    }

sealed interface SearchResult {
    data object NoQuery : SearchResult

    data object Searching : SearchResult

    data class Error(
        val ex: Exception,
    ) : SearchResult

    data class Success(
        val items: List<BaseItem?>,
    ) : SearchResult

    data class SuccessSeerr(
        val items: List<DiscoverItem>,
    ) : SearchResult
}

data class SearchState(
    val results: SnapshotStateMap<BaseItemKind, SearchResult> = SnapshotStateMap(),
    val seerrResults: SearchResult = SearchResult.NoQuery,
    val combinedResults: SearchResult = SearchResult.NoQuery,
    val possibleSearchableTypes: List<BaseItemKind> = emptyList(),
    val includedSearchableTypes: List<BaseItemKind> = emptyList(),
    val excludedSearchableTypes: List<BaseItemKind> = emptyList(),
    val discoverEnabled: Boolean = true,
)

private val allSearchableTypes =
    listOf(
        BaseItemKind.MOVIE,
        BaseItemKind.SERIES,
        BaseItemKind.EPISODE,
        BaseItemKind.BOX_SET,
        BaseItemKind.PERSON,
        BaseItemKind.TV_CHANNEL,
        BaseItemKind.LIVE_TV_PROGRAM,
        BaseItemKind.MUSIC_ALBUM,
        BaseItemKind.MUSIC_ARTIST,
        BaseItemKind.AUDIO,
        BaseItemKind.MUSIC_VIDEO,
        BaseItemKind.PLAYLIST,
        BaseItemKind.VIDEO,
        BaseItemKind.PHOTO,
        BaseItemKind.PHOTO_ALBUM,
    )

/** Most results a search fetches for each row */
internal const val SEARCH_LIMIT = 50

/** Most words offered above the keyboard */
private const val MAX_SUGGESTIONS = 5

// The longest genre or tag used in the voice button's hint, and the word starts asked for them
private const val HINT_LABEL_MAX = 18

// How many example searches are made and tried at the start, and how many library names are used
// without the plugin
private const val HINT_CANDIDATES = 16

// The kinds of titles a search of only a type word lists, newest first
private val NewestTypes = setOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE)

// How many collections are tried for the help's "person in a collection" example
private const val HINT_COLLECTION_TRIES = 6

// How long after start the examples are made (when none are saved), my guess
private const val HINT_START_DELAY_MS = 20_000L

// The saved hints' layout; older files are made again
private const val HINT_FILE_VERSION = 5

// How long the tried examples are kept before they are made again: 25 days
private const val HINT_KEEP_MS = 25L * 24 * 60 * 60 * 1000
private const val HINT_FALLBACK_WORDS = 20
private const val HINT_PREFIXES = "abdfhklmprst"
private const val HINT_PREFIX_COUNT = 6
private const val HINT_TOP_PER_PREFIX = 2
private const val HINT_PEOPLE_FALLBACK = 20

// How long a finished search is kept, to show again without asking the server, and how many
private const val SEARCH_CACHE_KEEP_MS = 10 * 60 * 1000L
private const val SEARCH_CACHE_SIZE = 20

/** Most people offered while a genre or tag is offered too */
private const val MAX_PEOPLE_WITH_LABELS = 2

/** The word being typed: the text after the last space or comma; empty right after one */
internal fun currentWord(query: String): String = query.substringAfterLast(' ').substringAfterLast(',')

/** The search with its last word replaced by [word], and a space after it for the next word */
internal fun replaceCurrentWord(
    query: String,
    word: String,
): String = query.dropLast(currentWord(query).length) + word + " "

/** Finds [prefix] at the start of a word, any case */
internal fun wordStart(prefix: String) = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(prefix), RegexOption.IGNORE_CASE)

/** Most words of one search looked up one by one */
private const val MAX_SEARCH_WORDS = 5

/**
 * How many movies or shows a required word is looked up in, as only those that match it are kept.
 * An educated guess: enough for a big genre, without fetching the whole library
 */
private const val REQUIRED_LIMIT = 500

/**
 * How many movies or shows a word's tags and genres are looked up in. A word can be in many tags
 * ("death" in dozens), and the server returns them in name order, so a small limit would drop
 * titles late in the alphabet and rank them lower. An educated guess
 */
private const val LABEL_LIMIT = 300

/** Most words of a tag or genre kept as one word in a search */
private const val MAX_PHRASE_WORDS = 6

/** Most words in a person's name found in a search */
private const val MAX_NAME_WORDS = 3

/** Height of a person's photo in the search heading, in pixels */
private const val PERSON_IMAGE_HEIGHT = 96

/** A person named in a search, shown as one word in the heading */
data class SearchPerson(
    val id: UUID,
    val name: String,
    val imageUrl: String?,
)

/** One part of a search: a word, or a person's whole name */
internal data class SearchToken(
    val text: String,
    val isPerson: Boolean,
) {
    /** The same word or name whatever its case */
    val key: String get() = text.lowercase()
}

/** The kinds of titles a type word first in a search names ("filmer", "tv shows"), or null */
internal fun searchTypeOf(text: String): Set<BaseItemKind>? =
    when (Words.types[queryWords(text).joinToString(" ").lowercase()]) {
        "movie" -> setOf(BaseItemKind.MOVIE, BaseItemKind.BOX_SET, BaseItemKind.PERSON)
        "series" -> setOf(BaseItemKind.SERIES, BaseItemKind.BOX_SET, BaseItemKind.PERSON)
        "episode" -> setOf(BaseItemKind.EPISODE, BaseItemKind.PERSON)
        else -> null
    }

/** Whether [words] start with one of [phrases] (lower case) of two words or more */
private fun startsWithPhrase(
    words: List<String>,
    phrases: Set<String>,
): Boolean =
    (MAX_PHRASE_WORDS downTo 2).any { n ->
        n <= words.size && words.subList(0, n).joinToString(" ").lowercase() in phrases
    }

/** The number of words of a type word at [start] of [words] ("tv shows": 2), or null */
private fun typeRun(
    words: List<String>,
    start: Int,
): Int? =
    (2 downTo 1).firstOrNull { n ->
        start + n <= words.size && searchTypeOf(words.subList(start, start + n).joinToString(" ")) != null
    }

/**
 * A search that starts with a type word: the rows to search and the rest of the search
 * ("serier med hästar" → series, "hästar"); null without one, or when nothing follows it
 */
internal fun typeFilter(
    query: String,
    phrases: Set<String> = emptySet(),
): Pair<Set<BaseItemKind>, String>? {
    val words = queryWords(query)
    if (startsWithPhrase(words, phrases)) return null
    val n = typeRun(words, 0) ?: return null
    val kinds = searchTypeOf(words.subList(0, n).joinToString(" ")) ?: return null
    var i = n
    if (words.getOrNull(i)?.lowercase() in Words.typeJoins) i++
    val rest = words.drop(i).joinToString(" ")
    return if (rest.isBlank()) null else kinds to rest
}

/** [text] without emoji (and the joiners and variation marks they come with), trimmed */
internal fun withoutEmoji(text: String): String =
    buildString {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val type = Character.getType(cp)
            val emoji =
                type == Character.OTHER_SYMBOL.toInt() ||
                    type == Character.SURROGATE.toInt() ||
                    cp == 0x200D ||
                    cp in 0xFE00..0xFE0F ||
                    cp in 0x1F3FB..0x1F3FF
            if (!emoji) appendCodePoint(cp)
            i += Character.charCount(cp)
        }
    }.replace(Regex("\\s+"), " ").trim()

/** An example search for the hint and the help, with a short note on what it shows */
data class HintExample(
    val text: String,
    val note: String,
)

/** The user's own lists a search can name */
internal enum class UserList { WATCHLIST, FAVORITES }

/** The list [text] names ("i min lista", "favoriter"), or null */
internal fun userList(text: String): UserList? {
    val phrase = queryWords(text).joinToString(" ").lowercase()
    return when (phrase) {
        in Words.watchlist -> UserList.WATCHLIST
        in Words.favorites -> UserList.FAVORITES
        else -> null
    }
}

/** The number of words of the longest way of naming a list at [start] of [words], or null */
private fun userListRun(
    words: List<String>,
    start: Int,
): Int? =
    (MAX_LIST_WORDS downTo 1).firstOrNull { n ->
        start + n <= words.size && userList(words.subList(start, start + n).joinToString(" ")) != null
    }

// The most words a way of naming a list has ("bland mina favoriter", "on my watchlist")
private const val MAX_LIST_WORDS = 3

// How long the watchlist's items are kept between rows and searches
private const val WATCHLIST_CACHE_MS = 60_000L

// The release word put before "på 90-talet" / "in the 90s" when it is left on its own
private const val SwedishReleaseVerb = "släppt"
private const val EnglishReleaseVerb = "released"

private fun queryWords(query: String) = query.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }

/** One part of a search as written: a word (or name, or tag of several words), or "och"/"eller" */
internal sealed interface SearchPart {
    data class Word(
        val token: SearchToken,
    ) : SearchPart

    /** "och" or "eller"; with no [text], an "och" the search implies but doesn't write */
    data class Operator(
        val text: String,
        val isOr: Boolean,
    ) : SearchPart
}

/**
 * A search read as words joined by "och" and "eller". Without either, every word is optional (as
 * before). With one of them, every word is needed, except that words joined by "eller" make one
 * [groups] entry of which one is enough: "70-talet och natur eller rymden" = 70-talet, and natur
 * or rymden. "eller" joins only the words right beside it
 */
internal data class SearchQuery(
    val parts: List<SearchPart>,
) {
    val hasOperators: Boolean get() = parts.any { it is SearchPart.Operator }

    /** The words, each once */
    val tokens: List<SearchToken>
        get() = parts.filterIsInstance<SearchPart.Word>().map { it.token }.distinctBy { it.key }

    /** Words joined by "eller" are one group; every group is needed when [hasOperators] */
    val groups: List<List<SearchToken>>
        get() {
            val groups = ArrayList<MutableList<SearchToken>>()
            var or = false
            for (part in parts) {
                when (part) {
                    is SearchPart.Operator -> {
                        or = part.isOr && groups.isNotEmpty()
                    }

                    is SearchPart.Word -> {
                        if (or) groups.last().add(part.token) else groups.add(mutableListOf(part.token))
                        or = false
                    }
                }
            }
            return groups.map { group -> group.distinctBy { it.key } }
        }

    /**
     * [groups] without the words made optional on their own ([optional], lower case), plus each
     * word made required ([required]) as a group of its own, also when "eller" joins it to others
     */
    fun neededGroups(
        optional: Set<String>,
        required: Set<String> = emptySet(),
    ): List<List<SearchToken>> {
        val kept = groups.filterNot { it.size == 1 && it.first().key in optional }
        val alone = kept.filter { it.size == 1 }.mapTo(HashSet()) { it.first().key }
        return kept + tokens.filter { it.key in required && it.key !in alone }.map { listOf(it) }
    }

    /**
     * The search without its word at [index] (of [tokens]), and the "och" or "eller" that joined it:
     * the "eller" after it if any (it leaves its group), else the joining word before it
     */
    fun without(index: Int): String {
        val key = tokens.getOrNull(index)?.key ?: return text()
        val kept = parts.toMutableList()
        val at = kept.indexOfFirst { it is SearchPart.Word && it.token.key == key }
        val after = kept.getOrNull(at + 1) as? SearchPart.Operator
        val before = kept.getOrNull(at - 1) as? SearchPart.Operator
        when {
            after?.isOr == true || (after != null && before == null) -> kept.subList(at, at + 2).clear()
            before != null -> kept.subList(at - 1, at + 1).clear()
            else -> kept.removeAt(at)
        }
        // "på 90-talet" only means release years after another word; alone it would become the
        // decade a story is set in, so it keeps its meaning as "släppt på 90-talet"
        val rewritten =
            kept.map { part ->
                val token = (part as? SearchPart.Word)?.token ?: return@map part
                val first = queryWords(token.text).firstOrNull()?.lowercase()
                if (first in Words.prepositions && releaseYears(token.text) != null) {
                    val verb = if (first in Swedish.prepositions) SwedishReleaseVerb else EnglishReleaseVerb
                    SearchPart.Word(token.copy(text = "$verb ${token.text}"))
                } else {
                    part
                }
            }
        return SearchQuery(rewritten).text()
    }

    /** The search with "och" and "eller" left out: every word optional again */
    fun withoutOperators(): String = SearchQuery(parts.filterIsInstance<SearchPart.Word>()).text()

    fun text(): String =
        parts
            .map {
                when (it) {
                    is SearchPart.Word -> it.token.text
                    is SearchPart.Operator -> it.text
                }
            }.filter { it.isNotEmpty() }
            .joinToString(" ")
}

/**
 * Reads a search: runs of words that are a name in [people] or a tag or genre in [phrases] (lower
 * case) make one word, "och"/"and"/"&" and "eller"/"or" join words, every other word is a word of
 * its own. A single word in [people] is a person known by their surname
 */
internal fun searchQuery(
    query: String,
    people: Set<String>,
    phrases: Set<String> = emptySet(),
): SearchQuery {
    val words = queryWords(query)
    val parts = ArrayList<SearchPart>()
    var i = 0
    // "filmer", "serier med" first: which rows to search, one word; "med" isn't shown. Not when
    // the search starts with a tag or collection of several words ("Filmer om film")
    typeRun(words, 0)?.takeIf { !startsWithPhrase(words, phrases) }?.let { n ->
        parts.add(SearchPart.Word(SearchToken(words.subList(0, n).joinToString(" "), isPerson = false)))
        i = n
        if (words.getOrNull(i)?.lowercase() in Words.typeJoins) i++
    }
    val typeWord = parts.isNotEmpty()
    while (i < words.size) {
        // "gjord på 90-talet", "made in 1994": the release years, one word of the search
        // After a word, "på 90-talet" / "in 1994" are the years its titles came out, and both are
        // needed: joined by an "och" that isn't written ("drama på 90-talet")
        val afterWord = parts.lastOrNull() is SearchPart.Word && !(typeWord && parts.size == 1)
        val personYears = if (afterWord) yearsAfterPreposition(words, i)?.first else null
        if (personYears != null) {
            parts.add(SearchPart.Operator("", isOr = false))
            parts.add(SearchPart.Word(SearchToken(words.subList(i, i + personYears).joinToString(" "), isPerson = false)))
            i += personYears
            continue
        }
        // "Brad Pitt i Julfilm": after a person, "i"/"in" + a word = both needed, joined by an
        // "och" that isn't written; the "i" is no word of the search
        val afterPerson = (parts.lastOrNull() as? SearchPart.Word)?.token?.isPerson == true
        if (afterPerson &&
            words[i].lowercase() in Words.prepositions &&
            i + 1 < words.size &&
            words[i + 1].lowercase() !in Words.joinWords
        ) {
            parts.add(SearchPart.Operator("", isOr = false))
            i++
            continue
        }
        // "i min lista", "favoriter": the movies and shows in that list. After a word, both are
        // needed ("skräck i min lista"), joined by an "och" that isn't written
        val list = userListRun(words, i)
        if (list != null) {
            if (afterWord) parts.add(SearchPart.Operator("", isOr = false))
            parts.add(SearchPart.Word(SearchToken(words.subList(i, i + list).joinToString(" "), isPerson = false)))
            i += list
            continue
        }
        val release = releaseRun(words, i) ?: settingRun(words, i)
        if (release != null) {
            parts.add(SearchPart.Word(SearchToken(words.subList(i, i + release).joinToString(" "), isPerson = false)))
            i += release
            continue
        }
        val n =
            (MAX_PHRASE_WORDS downTo 2).firstOrNull { n ->
                if (i + n > words.size) return@firstOrNull false
                val run = words.subList(i, i + n).joinToString(" ").lowercase()
                run in people || run in phrases || run in Words.shortForms
            }
        if (n != null) {
            val run = words.subList(i, i + n).joinToString(" ")
            parts.add(SearchPart.Word(SearchToken(run, isPerson = run.lowercase() in people)))
            i += n
        } else {
            val word = words[i].lowercase()
            when {
                word in Words.joinWords -> {
                    // Only between words; two in a row count as the last one
                    if (parts.lastOrNull() is SearchPart.Operator) parts.removeAt(parts.lastIndex)
                    if (parts.isNotEmpty()) parts.add(SearchPart.Operator(words[i], isOr = word in Words.or))
                }

                else -> {
                    parts.add(SearchPart.Word(SearchToken(words[i], isPerson = word in people)))
                }
            }
            i++
        }
    }
    if (parts.lastOrNull() is SearchPart.Operator) parts.removeAt(parts.lastIndex)
    return SearchQuery(parts)
}

/** The words of a search, each once, any case (see [searchQuery]); "och" and "eller" aren't words */
internal fun searchTokens(
    query: String,
    people: Set<String>,
    phrases: Set<String> = emptySet(),
): List<SearchToken> = searchQuery(query, people, phrases).tokens

/**
 * The single words of a search that could be someone's surname (lower case): words of letters,
 * at least three, not a joining word
 */
internal fun surnameWords(query: String): List<String> =
    queryWords(query)
        .take(MAX_SEARCH_WORDS * 2)
        .map { it.lowercase() }
        .filter {
            it.length >= 3 && it.all { c -> c.isLetter() || c == '-' || c == '\'' } && it !in Words.joinWords && it !in Words.phraseWords
        }.distinct()

/** Every run of two or three words in a search (lower case): the places a person's name could be */
internal fun nameRuns(query: String): List<String> {
    val words = queryWords(query).take(MAX_SEARCH_WORDS * 2).map { it.lowercase() }
    return (2..MAX_NAME_WORDS)
        .flatMap { n -> (0..words.size - n).map { words.subList(it, it + n).joinToString(" ") } }
        .distinct()
}

/** The separate words of a search, split at spaces and commas; empty for a single word */
internal fun searchWords(query: String): List<String> {
    val words =
        query
            .trim()
            .split(Regex("[\\s,]+"))
            .filter { it.isNotEmpty() && it.lowercase() !in Words.joinWords }
            .distinctBy { it.lowercase() }
    return if (words.size > 1) words.take(MAX_SEARCH_WORDS) else emptyList()
}

private val ShortYear = Regex("^'?(\\d{2})$")
private val YearSpan = Regex("^(\\d{4})[-–](\\d{4})$")

/** The words the search is read by, in English and the device's language */
private val Words get() = SearchLanguage.active

/**
 * The number of words of a release phrase starting at [start] of [words] ("gjord på 90-talet",
 * "made in the 90s", "släppt 1994", "2024 till 2026"), or null when there is none there
 */
internal fun releaseRun(
    words: List<String>,
    start: Int,
): Int? = releasePhrase(words, start)?.first

/**
 * A release phrase at [start]: its number of words and its years. A way of saying a title came
 * out ("kom ut på") before a year, decade or span of them; or a span of years on its own
 */
private fun releasePhrase(
    words: List<String>,
    start: Int,
): Pair<Int, IntRange>? {
    val verb = verbAt(words, start, Words.releaseRuns)
    var i = start
    if (verb != null) {
        i += verb.size
        if (words.getOrNull(i)?.lowercase() in Words.prepositions) i++
    }
    yearSpan(words, i, anyYears = verb != null)?.let { (n, years) -> return i - start + n to years }
    if (verb == null) return null
    if (words.getOrNull(i)?.lowercase() in Words.articles) i++
    val years = words.getOrNull(i)?.let { yearsOf(it) } ?: return null
    return i - start + 1 to years
}

/**
 * A span of years at [start]: "2024 till 2026", "mellan 2024 och 2026", "2024-2026"; its number of
 * words and its years. Without a way of saying a title came out before it ([anyYears] false), only
 * years in full count, so "80-talet till 90-talet" stays the decade tags
 */
private fun yearSpan(
    words: List<String>,
    start: Int,
    anyYears: Boolean,
): Pair<Int, IntRange>? {
    fun years(word: String?): IntRange? = word?.let { if (anyYears) yearsOf(it) else bareYear(it)?.let { year -> year..year } }
    YearSpan.matchEntire(words.getOrNull(start)?.trim().orEmpty())?.let { match ->
        val (from, to) = match.destructured
        return if (to.toInt() >= from.toInt()) 1 to from.toInt()..to.toInt() else null
    }
    var i = start
    val between = words.getOrNull(i)?.lowercase() in Words.between
    if (between) i++
    if (words.getOrNull(i)?.lowercase() in Words.articles) i++
    val from = years(words.getOrNull(i)) ?: return null
    i++
    val joiner = words.getOrNull(i)?.lowercase() ?: return null
    if (joiner !in Words.spanWords && !(between && joiner in Words.and)) return null
    i++
    if (words.getOrNull(i)?.lowercase() in Words.articles) i++
    val to = years(words.getOrNull(i)) ?: return null
    if (to.last < from.first) return null
    return i - start + 1 to from.first..to.last
}

/**
 * "på 90-talet", "in 1994", "i 2024 till 2026" at [start]: a preposition, then years; its number
 * of words and its years. Only read so after a word (see [searchQuery])
 */
private fun yearsAfterPreposition(
    words: List<String>,
    start: Int,
): Pair<Int, IntRange>? {
    if (words.getOrNull(start)?.lowercase() !in Words.prepositions) return null
    var i = start + 1
    yearSpan(words, i, anyYears = true)?.let { (n, years) -> return i - start + n to years }
    if (words.getOrNull(i)?.lowercase() in Words.articles) i++
    val years = words.getOrNull(i)?.let { yearsOf(it) } ?: return null
    return i - start + 1 to years
}

/** The longest of [verbs] at [start] of [words], or null */
private fun verbAt(
    words: List<String>,
    start: Int,
    verbs: List<List<String>>,
): List<String>? =
    verbs
        .filter { verb -> verb.indices.all { words.getOrNull(start + it)?.lowercase() == verb[it] } }
        .maxByOrNull { it.size }

/**
 * The number of words of a setting phrase starting at [start] of [words] ("utspelar sig på
 * 90-talet", "set in the 80s"): a decade, looked up as the decade tag
 */
internal fun settingRun(
    words: List<String>,
    start: Int,
): Int? = phraseRun(words, start, Words.settingRuns) { settingDecadeOf(it) != null }

/** The decade tag a setting phrase stands for ("set in the 80s": "1980s"), or null */
internal fun settingDecade(text: String): String? {
    val words = queryWords(text)
    if (words.isEmpty() || settingRun(words, 0) != words.size) return null
    return settingDecadeOf(words.last())
}

/**
 * A century as the library's tags name it: "1800-talet" or "1800s" → "19th century" (TMDb's
 * keywords are English), or null
 */
internal fun centuryTag(word: String): String? {
    val match = Words.fullYears.matchEntire(word.trim()) ?: return null
    val (digits, suffix) = match.destructured
    val year = digits.toInt()
    if (suffix.isEmpty() || year % 100 != 0 || year > 1900) return null
    val century = year / 100 + 1
    val ending =
        when {
            century % 100 in 11..13 -> "th"
            century % 10 == 1 -> "st"
            century % 10 == 2 -> "nd"
            century % 10 == 3 -> "rd"
            else -> "th"
        }
    return "$century$ending century"
}

/** "19th century" → "1800s", the other way centuries are tagged; null for anything else */
internal fun centuryYears(tag: String): String? {
    val match = CenturyTag.matchEntire(tag.trim()) ?: return null
    return "${(match.groupValues[1].toInt() - 1) * 100}s"
}

private val CenturyTag = Regex("^(\\d{1,2})(st|nd|rd|th) century$", RegexOption.IGNORE_CASE)

/** A decade, short or in full, in full: "80s" → "1980s", "1940-talet" stays; a century as [centuryTag] */
private fun settingDecadeOf(word: String): String? {
    centuryTag(word)?.let { return it }
    val full = decadeForm(word) ?: word.trim()
    val match = Words.fullYears.matchEntire(full) ?: return null
    val (digits, suffix) = match.destructured
    return full.takeIf { suffix.isNotEmpty() && digits.toInt() % 10 == 0 }
}

/** Words of [verbs] at [start], then "på"/"in"/… and "the" if there, then a word [last] accepts */
private fun phraseRun(
    words: List<String>,
    start: Int,
    verbs: List<List<String>>,
    last: (String) -> Boolean,
): Int? {
    val verb = verbAt(words, start, verbs) ?: return null
    var i = start + verb.size
    if (words.getOrNull(i)?.lowercase() in Words.prepositions) i++
    if (words.getOrNull(i)?.lowercase() in Words.articles) i++
    val word = words.getOrNull(i) ?: return null
    return if (last(word)) i - start + 1 else null
}

/** A year written on its own ("2024", from 1900 to next year), also read as a release year */
internal fun bareYear(text: String): Int? =
    text
        .trim()
        .takeIf { it.length == 4 && it.all(Char::isDigit) }
        ?.toInt()
        ?.takeIf { it in 1900..LocalDate.now().year + 1 }

/** The year the library's first title came out, once known */
@Volatile
internal var EarliestRelease: Int? = null

/**
 * A release phrase whose years end before the library's first title ("på 1800-talet"), or a
 * century after just a preposition ("på 1900-talet"): the decade or century tag of when a story is
 * set, or null
 */
private fun tooEarlyTag(text: String): String? {
    val words = queryWords(text)
    if (words.isEmpty()) return null
    val release = releasePhrase(words, 0)?.takeIf { it.first == words.size }?.second
    // "på 1900-talet": a century after just a preposition is when a story is set
    if (release == null && yearsAfterPreposition(words, 0)?.takeIf { it.first == words.size } != null) {
        centuryTag(words.last())?.let { return it }
    }
    val earliest = EarliestRelease ?: return null
    val years = release ?: yearsAfterPreposition(words, 0)?.takeIf { it.first == words.size }?.second
    if (years == null || years.last >= earliest) return null
    return settingDecadeOf(words.last())
}

/** The release years a word of the search stands for ("gjord på 90-talet": 1990..1999), or null */
internal fun releaseYears(text: String): IntRange? {
    val words = queryWords(text)
    if (words.isEmpty()) return null
    val years = (releasePhrase(words, 0) ?: yearsAfterPreposition(words, 0))?.takeIf { it.first == words.size }?.second
    // Before the library's first title ("kärlek på 1800-talet"), or a whole century after "på"
    // ("kärlek på 1900-talet"): when the story is set, see [labelForm]
    if (years != null && tooEarlyTag(text) != null) return null
    return years
}

/**
 * "1994", or "94" / "'94" → 1994..1994 (two digits up to this year's are the 2000s); a decade,
 * short or in full ("90-talet", "1990s") → its ten years
 */
private fun yearsOf(word: String): IntRange? {
    ShortYear.matchEntire(word.trim())?.let { match ->
        val digits = match.groupValues[1].toInt()
        val year = digits + if (digits <= LocalDate.now().year % 100) 2000 else 1900
        return year..year
    }
    val match = Words.fullYears.matchEntire(decadeForm(word) ?: word.trim()) ?: return null
    val (digits, suffix) = match.destructured
    val year = digits.toInt()
    return when {
        suffix.isEmpty() -> year..year

        // "1800-talet", "1900s": a century ("2000-talet" is read as the 2000s)
        year % 100 == 0 && year <= 1900 -> year..year + 99

        year % 10 == 0 -> year..year + 9

        else -> null
    }
}

/**
 * How a word is looked up among tags and genres: short decades in full (see [decadeForm]) and
 * common short forms of a genre or tag as it is written ("scifi" as "Science Fiction")
 */
internal fun labelForm(word: String): String =
    settingDecade(word) ?: tooEarlyTag(word) ?: centuryTag(word) ?: decadeForm(word) ?: Words.shortForms[word.trim().lowercase()] ?: word

/**
 * A decade written with two digits, in full, the way decade tags are written: "80-talet" →
 * "1980-talet", "70s" or "'70s" → "1970s". 00 and 10 are the 2000s and 2010s, 20 the 2020s, the
 * rest the 1900s. Null for anything else, a full decade like "1970s" included
 */
internal fun decadeForm(word: String): String? {
    val words = Words
    val match = words.shortDecade.matchEntire(word.trim()) ?: return null
    val (digits, suffix) = match.destructured
    val century = if (digits.toInt() <= 20) "20" else "19"
    return century + digits + (words.decadeEndings[suffix.lowercase()] ?: suffix)
}

/** Finds [text] as whole words only, any case: "christmas" in "Christmas Eve", not "chri" */
internal fun wholeWords(text: String) =
    Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(text.trim()) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)

// A saved frequent person is added to the results when the name matches at least this well: the
// query is in the name (300, plus a small bonus for the type; see SearchRelevance), not a merely
// similar name
private const val FREQUENT_PERSON_MIN_MATCH = 310

private const val MAX_RECENT_SEARCHES = 20

// Collections asked for by a word, and the most of them a word stands for
private const val COLLECTION_LOOKUP_LIMIT = 20
private const val MAX_COLLECTIONS_PER_WORD = 5

// People asked for when looking up a surname: enough to find the one in the most titles
private const val SURNAME_LOOKUP_LIMIT = 30

// How many movies and shows a person is in, in the library (0 for anything that isn't a person)
internal val BaseItem.libraryAppearances: Int
    get() =
        if (type == BaseItemKind.PERSON) {
            (data.movieCount ?: 0) + (data.seriesCount ?: 0)
        } else {
            0
        }
