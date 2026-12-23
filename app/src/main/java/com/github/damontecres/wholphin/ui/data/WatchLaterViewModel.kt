package com.github.damontecres.wholphin.ui.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.WatchLaterService
import com.github.damontecres.wholphin.ui.launchDefault
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Gives context menus access to the watchlist */
@HiltViewModel
class WatchLaterViewModel
    @Inject
    constructor(
        private val watchLaterService: WatchLaterService,
    ) : ViewModel() {
        fun add(item: BaseItem) {
            viewModelScope.launchDefault { watchLaterService.add(item) }
        }
    }
