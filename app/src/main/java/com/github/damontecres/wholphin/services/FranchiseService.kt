package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.ItemRowFields
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The other movies in a movie's franchise (trilogy, series of films), as TMDb groups them: the
 * TMDb collection id Jellyfin stores on each movie ("TmdbCollection"). This is independent of
 * the library's own collections, which may group movies in other ways
 */
@Singleton
class FranchiseService
    @Inject
    constructor(
        private val api: ApiClient,
        private val serverRepository: ServerRepository,
    ) {
        /** A franchise: its name when known (from a matching collection), and its movies in order */
        data class Franchise(
            val name: String?,
            val movies: List<BaseItem>,
        )

        // TMDb collection id -> movie ids and collection names, built once from the whole library
        private data class Index(
            val movies: Map<String, List<UUID>>,
            val names: Map<String, String>,
            val userId: UUID?,
            val builtAt: Long,
        )

        private var index: Index? = null
        private val indexLock = Mutex()

        /** The franchise [movie] belongs to, or null when it has none or is alone in the library */
        suspend fun franchiseOf(movie: BaseItem): Franchise? {
            val collectionId = movie.data.providerIds?.get(TMDB_COLLECTION) ?: return null
            val index = index()
            val ids = index.movies[collectionId].orEmpty()
            if (ids.size < 2) return null
            val movies =
                api.itemsApi
                    .getItems(
                        GetItemsRequest(
                            userId = serverRepository.currentUser?.id,
                            ids = ids,
                            fields = ItemRowFields,
                            // In release order, like the parts of a series
                            sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME),
                            sortOrder = listOf(SortOrder.ASCENDING, SortOrder.ASCENDING, SortOrder.ASCENDING),
                        ),
                    ).content.items
                    .map { BaseItem(it) }
            return Franchise(index.names[collectionId], movies)
        }

        private suspend fun index(): Index =
            indexLock.withLock {
                val userId = serverRepository.currentUser?.id
                index
                    ?.takeIf { it.userId == userId && System.currentTimeMillis() - it.builtAt < MAX_AGE_MS }
                    ?.let { return it }
                // Only the provider ids are needed, so the list stays small
                val movies =
                    api.itemsApi
                        .getItems(
                            GetItemsRequest(
                                userId = userId,
                                includeItemTypes = listOf(BaseItemKind.MOVIE),
                                recursive = true,
                                fields = listOf(ItemFields.PROVIDER_IDS),
                                enableImages = false,
                                enableUserData = false,
                            ),
                        ).content.items
                // Collections made from TMDb carry the same id as "Tmdb", and give the name
                val collections =
                    api.itemsApi
                        .getItems(
                            GetItemsRequest(
                                userId = userId,
                                includeItemTypes = listOf(BaseItemKind.BOX_SET),
                                recursive = true,
                                fields = listOf(ItemFields.PROVIDER_IDS),
                                enableImages = false,
                                enableUserData = false,
                            ),
                        ).content.items
                Index(
                    movies =
                        movies
                            .mapNotNull { dto -> dto.providerIds?.get(TMDB_COLLECTION)?.let { it to dto.id } }
                            .groupBy({ it.first }, { it.second }),
                    names =
                        collections
                            .mapNotNull { dto ->
                                val id = dto.providerIds?.get("Tmdb") ?: return@mapNotNull null
                                dto.name?.let { id to it }
                            }.toMap(),
                    userId = userId,
                    builtAt = System.currentTimeMillis(),
                ).also { index = it }
            }

        private companion object {
            const val TMDB_COLLECTION = "TmdbCollection"

            // The library changes now and then; the index is built again after this long
            const val MAX_AGE_MS = 30 * 60 * 1000L
        }
    }
