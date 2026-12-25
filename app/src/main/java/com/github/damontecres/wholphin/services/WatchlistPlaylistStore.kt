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

/** Where an account's watchlist lives */
sealed interface WatchlistSetting {
    /** No watchlist; the app hides it */
    data object Off : WatchlistSetting

    /** A private server playlist, found by name */
    data class Playlist(
        val name: String,
    ) : WatchlistSetting

    /** The server's per-user Likes flag, shared with the web client and other apps */
    data object Likes : WatchlistSetting
}

/**
 * Where the watchlist is kept (a playlist by name, or the Likes flag), separately for each account (server + user).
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

        private suspend fun readSetting(user: JellyfinUser?): WatchlistSetting {
            val name = read(user)
            return when {
                user == null -> WatchlistSetting.Off
                prefs.getBoolean(likesKey(user), false) -> WatchlistSetting.Likes
                name != null -> WatchlistSetting.Playlist(name)
                else -> WatchlistSetting.Off
            }
        }

        private fun likesKey(user: JellyfinUser) = "${key(user)}/likes"

        /** The current account's watchlist setting */
        suspend fun setting(): WatchlistSetting = readSetting(serverRepository.currentUser)

        /** Like [setting], updated when the account or the value changes */
        val settingFlow: Flow<WatchlistSetting> =
            combine(serverRepository.currentUserFlow, changes) { user, _ -> user }
                .map { readSetting(it) }

        /** The current account's watchlist playlist name, or null when it has none (off, or using Likes) */
        suspend fun name(): String? = (setting() as? WatchlistSetting.Playlist)?.name

        /** Like [name], updated when the account or the value changes */
        val nameFlow: Flow<String?> = settingFlow.map { (it as? WatchlistSetting.Playlist)?.name }

        /** Uses the playlist with this name; a blank name turns the watchlist off */
        suspend fun set(name: String) {
            val user = serverRepository.currentUser ?: return
            mutex.withLock {
                migrateLegacy(user)
                prefs.edit {
                    putString(key(user), name.trim())
                    putBoolean(likesKey(user), false)
                }
            }
            changes.value++
        }

        /** Uses the server's Likes flag as the watchlist. The chosen playlist name is kept in case the user switches back. */
        suspend fun useLikes() {
            val user = serverRepository.currentUser ?: return
            mutex.withLock {
                migrateLegacy(user)
                prefs.edit { putBoolean(likesKey(user), true) }
            }
            changes.value++
        }

        private companion object {
            const val MIGRATED = "migrated_from_device_settings"
        }
    }
