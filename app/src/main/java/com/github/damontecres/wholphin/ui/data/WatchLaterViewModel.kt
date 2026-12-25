package com.github.damontecres.wholphin.ui.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.WatchLaterService
import com.github.damontecres.wholphin.services.WatchlistStore
import com.github.damontecres.wholphin.ui.launchDefault
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Gives context menus access to the watchlist */
@HiltViewModel
class WatchLaterViewModel
    @Inject
    constructor(
        private val watchLaterService: WatchLaterService,
        watchlistStore: WatchlistStore,
    ) : ViewModel() {
        /** False when the watchlist is off for the signed-in account */
        val enabled: Flow<Boolean> = watchlistStore.enabledFlow

        fun add(item: BaseItem) {
            viewModelScope.launchDefault { watchLaterService.add(item) }
        }
    }
