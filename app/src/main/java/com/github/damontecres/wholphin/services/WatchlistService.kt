package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.data.ServerRepository
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the signed-in account's watchlist: the movies and series it has liked on the server.
 * Likes have no order and no "liked at" date, so they come newest added to the library first.
 */
@Singleton
class WatchlistService
    @Inject
    constructor(
        private val api: ApiClient,
        private val serverRepository: ServerRepository,
        private val store: WatchlistStore,
    ) {
        /** The watchlist's items, or null when the watchlist is off */
        suspend fun items(
            userId: UUID? = serverRepository.currentUser?.id,
            fields: List<ItemFields>? = null,
        ): List<BaseItemDto>? {
            if (!store.enabled()) return null
            return api.libraryApi
                .getItems(
                    GetItemsRequest(
                        userId = userId,
                        filters = listOf(ItemFilter.LIKES),
                        includeItemTypes = LIKED_TYPES,
                        recursive = true,
                        fields = fields,
                        sortBy = listOf(ItemSortBy.DATE_CREATED),
                        sortOrder = listOf(SortOrder.DESCENDING),
                        limit = LIKES_LIMIT,
                        enableTotalRecordCount = false,
                    ),
                ).content.items
        }

        companion object {
            /** What can be on the watchlist when it is the Likes flag: a series is liked as itself, not as an episode */
            val LIKED_TYPES = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)
            private const val LIKES_LIMIT = 500
        }
    }
