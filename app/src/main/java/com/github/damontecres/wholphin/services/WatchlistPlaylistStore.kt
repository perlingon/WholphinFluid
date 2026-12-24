package com.github.damontecres.wholphin.services

import android.content.Context
import androidx.core.content.edit
import androidx.datastore.core.DataStore
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.JellyfinUser
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.preferences.updateHomePagePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which playlist is the watchlist, kept separately for each account (server + user).
 * An account that has not chosen one has the watchlist off, and the app hides it.
 *
 * The value used to be one device-wide setting in [AppPreferences]. The first time the store is read
 * with a signed-in account, that old value moves to that account and is cleared from the device-wide settings.
 */
@Singleton
class WatchlistPlaylistStore
    @Inject
    constructor(
        @param:ApplicationContext context: Context,
        private val serverRepository: ServerRepository,
        private val appPreferences: DataStore<AppPreferences>,
    ) {
        private val prefs = context.applicationContext.getSharedPreferences("watchlist_playlist", Context.MODE_PRIVATE)
        private val mutex = Mutex()
        private val changes = MutableStateFlow(0)

        private fun key(user: JellyfinUser) = "${user.serverId}/${user.id}"

        private suspend fun migrateLegacy(user: JellyfinUser) {
            if (prefs.getBoolean(MIGRATED, false)) return
            val legacy =
                appPreferences.data
                    .first()
                    .homePagePreferences.watchlistPlaylist
            if (legacy.isNotBlank() && !prefs.contains(key(user))) {
                prefs.edit { putString(key(user), legacy) }
            }
            appPreferences.updateData { it.updateHomePagePreferences { watchlistPlaylist = "" } }
            prefs.edit { putBoolean(MIGRATED, true) }
        }

        private suspend fun read(user: JellyfinUser?): String? =
            mutex.withLock {
                if (user == null) return@withLock null
                migrateLegacy(user)
                prefs.getString(key(user), null)?.ifBlank { null }
            }

        /** The current account's watchlist playlist name, or null when the watchlist is off for it (no name chosen) */
        suspend fun name(): String? = read(serverRepository.currentUser)

        /** Like [name], updated when the account or the value changes */
        val nameFlow: Flow<String?> =
            combine(serverRepository.currentUserFlow, changes) { user, _ -> user }
                .map { read(it) }

        suspend fun set(name: String) {
            val user = serverRepository.currentUser ?: return
            mutex.withLock {
                migrateLegacy(user)
                prefs.edit { putString(key(user), name.trim()) }
            }
            changes.value++
        }

        private companion object {
            const val MIGRATED = "migrated_from_device_settings"
        }
    }
