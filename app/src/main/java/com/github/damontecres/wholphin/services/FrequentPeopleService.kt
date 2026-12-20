package com.github.damontecres.wholphin.services

import android.content.Context
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.services.hilt.IoCoroutineScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * A person credited in two or more movies or shows in the library
 */
@Serializable
data class FrequentPerson(
    val id: String,
    val name: String,
    val imageTag: String? = null,
    val movies: Int = 0,
    val series: Int = 0,
) {
    /** As a search result, with the counts the search sorts by */
    fun toDto(): BaseItemDto =
        BaseItemDto(
            id = UUID.fromString(id),
            name = name,
            type = BaseItemKind.PERSON,
            imageTags = imageTag?.let { mapOf(ImageType.PRIMARY to it) },
            movieCount = movies,
            seriesCount = series,
        )
}

@Serializable
data class FrequentPeople(
    val builtAt: Long = 0,
    val people: List<FrequentPerson> = emptyList(),
)

/**
 * Keeps a list of the people credited in two or more movies or shows in the library, saved on the
 * device. A person search only gets the server's first matches, so people from this list who
 * match are added to the results, and someone who is in a lot of the library isn't left out.
 * Only used when the server has no Media Insights plugin, which keeps the same list
 */
@Singleton
class FrequentPeopleService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val api: ApiClient,
        private val serverRepository: ServerRepository,
        private val mediaInsightsService: MediaInsightsService,
        @param:IoCoroutineScope private val scope: CoroutineScope,
    ) {
        private val json = Json { ignoreUnknownKeys = true }
        private val people = MutableStateFlow<FrequentPeople?>(null)
        private val refreshMutex = Mutex()

        init {
            scope.launch {
                serverRepository.currentUserFlow
                    .map { it?.id }
                    .distinctUntilChanged()
                    .collectLatest { userId ->
                        people.value = null
                        if (userId != null) {
                            people.value = loadFromDisk(userId)
                            // Let the app finish starting before building in the background
                            delay(STARTUP_DELAY)
                            refreshIfOld()
                        }
                    }
            }
        }

        /** The saved list, or empty before it has been built */
        fun current(): List<FrequentPerson> = people.value?.people.orEmpty()

        private suspend fun refreshIfOld() {
            val builtAt = people.value?.builtAt ?: 0
            if (System.currentTimeMillis() - builtAt < MAX_AGE.inWholeMilliseconds) return
            // The Media Insights plugin keeps the same list on the server; the search asks it first,
            // so this one is only built when the plugin isn't there to answer
            if (mediaInsightsService.searchPeople(PLUGIN_PROBE, 1) != null) return
            try {
                refresh()
            } catch (ex: Exception) {
                Timber.w(ex, "Error building the frequent people list")
            }
        }

        /**
         * Count everyone credited in the library's movies and shows, a page at a time, and keep the
         * people in two or more
         */
        private suspend fun refresh() =
            refreshMutex.withLock {
                val userId = serverRepository.currentUser?.id ?: return@withLock
                Timber.d("Building frequent people list")
                val counts = HashMap<UUID, Counts>()
                var start = 0
                while (true) {
                    val page =
                        api.libraryApi
                            .getItems(
                                GetItemsRequest(
                                    userId = userId,
                                    recursive = true,
                                    includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
                                    fields = listOf(ItemFields.PEOPLE),
                                    enableImages = false,
                                    enableUserData = false,
                                    enableTotalRecordCount = false,
                                    startIndex = start,
                                    limit = PAGE_SIZE,
                                ),
                            ).content.items
                    page.forEach { item ->
                        // Each person once per title, whatever their roles in it
                        item.people.orEmpty().distinctBy { it.id }.forEach { person ->
                            val c = counts.getOrPut(person.id) { Counts(person.name.orEmpty(), person.primaryImageTag) }
                            if (item.type == BaseItemKind.SERIES) c.series++ else c.movies++
                        }
                    }
                    if (page.size < PAGE_SIZE) break
                    start += PAGE_SIZE
                }
                val list =
                    FrequentPeople(
                        builtAt = System.currentTimeMillis(),
                        people =
                            counts
                                .filter { (_, c) -> c.movies + c.series >= 2 && c.name.isNotBlank() }
                                .map { (id, c) -> FrequentPerson(id.toString(), c.name, c.imageTag, c.movies, c.series) },
                    )
                people.value = list
                save(userId, list)
                Timber.d("Built frequent people list with %s people", list.people.size)
            }

        private class Counts(
            val name: String,
            val imageTag: String?,
            var movies: Int = 0,
            var series: Int = 0,
        )

        private fun file(userId: UUID) = File(context.filesDir, "frequent_people_$userId.json")

        private fun loadFromDisk(userId: UUID): FrequentPeople? =
            try {
                file(userId).takeIf { it.exists() }?.readText()?.let {
                    json.decodeFromString(FrequentPeople.serializer(), it)
                }
            } catch (ex: Exception) {
                Timber.w(ex, "Error reading saved frequent people list")
                null
            }

        private fun save(
            userId: UUID,
            list: FrequentPeople,
        ) {
            try {
                val target = file(userId)
                val temp = File(target.parentFile, target.name + ".tmp")
                temp.writeText(json.encodeToString(FrequentPeople.serializer(), list))
                temp.renameTo(target)
            } catch (ex: Exception) {
                Timber.w(ex, "Error saving frequent people list")
            }
        }

        companion object {
            /** Rebuilt in the background when the app starts and the list is older than this */
            private val MAX_AGE = 24.hours
            private val STARTUP_DELAY = 20.seconds
            private const val PAGE_SIZE = 200

            // Any search, to see whether the plugin answers
            private const val PLUGIN_PROBE = "e"
        }
    }
