package com.github.damontecres.wholphin.services

import android.content.Context
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.Person
import com.github.damontecres.wholphin.ui.letNotEmpty
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.ItemFields
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gets people in media, specifically to check if they are favorited or not
 */
@Singleton
class PeopleFavorites
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val api: ApiClient,
    ) {
        suspend fun getPeopleFor(item: BaseItem): List<Person> =
            item.data.people.orEmpty().map { it.id }.chunked(50).let { chunks ->
                // With item counts, so a card can show how many titles in the library a person is in
                val items =
                    chunks
                        .map {
                            api.libraryApi
                                .getItems(ids = it, fields = listOf(ItemFields.ITEM_COUNTS))
                                .content.items
                        }.flatten()
                val favorites = items.associateBy({ it.id }, { it.userData?.isFavorite ?: false })
                val appearances = items.associateBy({ it.id }, { (it.movieCount ?: 0) + (it.seriesCount ?: 0) })
                val people =
                    item.data.people
                        ?.letNotEmpty { people ->
                            people.map {
                                Person.fromDto(
                                    context,
                                    it,
                                    favorites[it.id] ?: false,
                                    api,
                                    appearances[it.id] ?: 0,
                                )
                            }
                        }.orEmpty()
                people
            }
    }
