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
 * Whether the watchlist ("Vill se") is on, kept separately for each account (server + user).
 * The watchlist is the server's Likes flag (see [WatchlistService]); when it is off the app hides it.
 *
 * Earlier versions kept the watchlist in a playlist chosen by name. An account that had one chosen
 * has the watchlist on, now as Likes. Before that, the name was one device-wide setting in [AppPreferences];
 * the first time the store is read with a signed-in account, that old value moves to that account
 * and is cleared from the device-wide settings.
 */
@Singleton
class WatchlistStore
    @Inject
    constructor(
        @param:ApplicationContext context: Context,
        private val serverRepository: ServerRepository,
        private val appPreferences: DataStore<AppPreferences>,
    ) {
        // The file keeps its old name so that earlier choices are found
        private val prefs = context.applicationContext.getSharedPreferences("watchlist_playlist", Context.MODE_PRIVATE)
        private val mutex = Mutex()
        private val changes = MutableStateFlow(0)

        private fun key(user: JellyfinUser) = "${user.serverId}/${user.id}"

        private fun likesKey(user: JellyfinUser) = "${key(user)}/likes"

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

        private suspend fun read(user: JellyfinUser?): Boolean =
            mutex.withLock {
                if (user == null) return@withLock false
                migrateLegacy(user)
                prefs.getBoolean(likesKey(user), false) || !prefs.getString(key(user), null).isNullOrBlank()
            }

        /** True when the watchlist is on for the current account */
        suspend fun enabled(): Boolean = read(serverRepository.currentUser)

        /** Like [enabled], updated when the account or the value changes */
        val enabledFlow: Flow<Boolean> =
            combine(serverRepository.currentUserFlow, changes) { user, _ -> user }
                .map { read(it) }

        suspend fun setEnabled(enabled: Boolean) {
            val user = serverRepository.currentUser ?: return
            mutex.withLock {
                migrateLegacy(user)
                prefs.edit {
                    putBoolean(likesKey(user), enabled)
                    if (!enabled) remove(key(user))
                }
            }
            changes.value++
        }

        private companion object {
            const val MIGRATED = "migrated_from_device_settings"
        }
    }
