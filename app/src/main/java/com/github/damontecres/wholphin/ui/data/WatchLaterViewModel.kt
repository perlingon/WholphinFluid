package com.github.damontecres.wholphin.ui.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.WatchLaterService
import com.github.damontecres.wholphin.services.WatchlistPlaylistStore
import com.github.damontecres.wholphin.services.WatchlistSetting
import com.github.damontecres.wholphin.ui.launchDefault
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Gives context menus access to the watchlist */
@HiltViewModel
class WatchLaterViewModel
    @Inject
    constructor(
        private val watchLaterService: WatchLaterService,
        watchlistPlaylistStore: WatchlistPlaylistStore,
    ) : ViewModel() {
        /** False when the watchlist is off for the signed-in account */
        val enabled: Flow<Boolean> = watchlistPlaylistStore.settingFlow.map { it != WatchlistSetting.Off }

        fun add(item: BaseItem) {
            viewModelScope.launchDefault { watchLaterService.add(item) }
        }
    }
