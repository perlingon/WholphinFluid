package com.github.damontecres.wholphin.services

import android.content.Context
import androidx.core.content.edit
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.JellyfinUser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether the watchlist ("Vill se") is on, kept separately for each account (server + user).
 * The watchlist is the server's Likes flag (see [WatchlistService]), which every Jellyfin server has,
 * so it is on until the account turns it off. When it is off the app hides it.
 */
@Singleton
class WatchlistStore
    @Inject
    constructor(
        @param:ApplicationContext context: Context,
        private val serverRepository: ServerRepository,
    ) {
        // The file keeps its old name so that earlier choices are found
        private val prefs = context.applicationContext.getSharedPreferences("watchlist_playlist", Context.MODE_PRIVATE)
        private val changes = MutableStateFlow(0)

        private fun likesKey(user: JellyfinUser) = "${user.serverId}/${user.id}/likes"

        private fun read(user: JellyfinUser?): Boolean = user != null && prefs.getBoolean(likesKey(user), true)

        /** True when the watchlist is on for the current account */
        fun enabled(): Boolean = read(serverRepository.currentUser)

        /** Like [enabled], updated when the account or the value changes */
        val enabledFlow: Flow<Boolean> =
            combine(serverRepository.currentUserFlow, changes) { user, _ -> user }
                .map { read(it) }

        fun setEnabled(enabled: Boolean) {
            val user = serverRepository.currentUser ?: return
            prefs.edit { putBoolean(likesKey(user), enabled) }
            changes.value++
        }
    }
