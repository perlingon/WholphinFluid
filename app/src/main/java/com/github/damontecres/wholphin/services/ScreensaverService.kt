package com.github.damontecres.wholphin.services

import android.content.Context
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import coil3.imageLoader
import coil3.request.ImageRequest
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.hilt.DefaultCoroutineScope
import com.github.damontecres.wholphin.ui.components.MiddleBackdrop
import com.github.damontecres.wholphin.ui.components.ScreensaverItem
import com.github.damontecres.wholphin.ui.formatDate
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.util.ApiRequestPager
import com.github.damontecres.wholphin.util.ExceptionHandler
import com.github.damontecres.wholphin.util.GetItemsRequestHandler
import com.github.damontecres.wholphin.util.WholphinDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

/**
 * Handles the queue of items to show on the screensaver, both in-app or OS
 */
@Singleton
class ScreensaverService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:DefaultCoroutineScope private val scope: CoroutineScope,
        private val api: ApiClient,
        private val userPreferencesService: UserPreferencesService,
        private val imageUrlService: ImageUrlService,
        private val backdropService: BackdropService,
        private val backdropMaskService: BackdropMaskService,
    ) {
        private val _state = MutableStateFlow(ScreensaverState(false, false, false, false))
        val state: StateFlow<ScreensaverState> = _state

        val keepScreenOn = MutableStateFlow(false)

        private val _currentItem = MutableStateFlow<BaseItem?>(null)

        /**
         * The item currently shown on the screensaver, if any
         */
        val currentItem: StateFlow<BaseItem?> = _currentItem

        private var waitJob: Job? = null
        private var dimJob: Job? = null

        /**
         * Pages (view models) currently asking to keep the screen on, such as a playing video.
         * The screensaver stays paused while any of them holds on. Tracking each owner means a
         * page that closes late (e.g. the previous episode's player) can't unpause the screensaver
         * for the page that is playing now.
         */
        private val keepOnOwners = mutableSetOf<Any>()

        init {
            userPreferencesService.flow
                .onEach { prefs ->
                    _state.update {
                        val enabled =
                            prefs.appPreferences.interfacePreferences.screensaverPreference.enabled
                        val paused = synchronized(keepOnOwners) { keepOnOwners.isNotEmpty() }
                        keepScreenOnInternal(enabled || paused)
                        // Keep "paused" when preferences change (e.g. a subtitle style saved from
                        // the player), otherwise the screensaver could start during playback
                        ScreensaverState(
                            enabled = enabled,
                            enabledTemp = false,
                            active = false,
                            paused = paused,
                            dimEnabled = prefs.appPreferences.interfacePreferences.screensaverPreference.dimEnabled,
                            dimActive = false,
                        )
                    }
                }.launchIn(scope)
        }

        /**
         * Reset the timer before showing the in-app screensaver
         */
        fun pulse() {
            waitJob?.cancel()
            if (_state.value.enabled) {
//                Timber.v("pulse")
                _state.update {
                    if (!it.active) {
                        it.copy(
                            active = false,
                            dimActive = false,
                        )
                    } else {
                        it
                    }
                }

                if (!_state.value.paused) {
                    waitJob =
                        scope.launch(ExceptionHandler()) {
                            val startDelay =
                                userPreferencesService
                                    .getCurrent()
                                    .appPreferences.interfacePreferences.screensaverPreference.startDelay.milliseconds
                            delay(startDelay)
                            _state.update {
                                if (it.paused) {
                                    it
                                } else {
                                    it.copy(
                                        active = true,
                                        dimActive = it.dimEnabled,
                                    )
                                }
                            }
                        }
                }
            }
            dimJob?.cancel()
            if (_state.value.dimEnabled) {
                _state.update {
                    it.copy(dimActive = false)
                }
                if (!_state.value.paused) {
                    dimJob =
                        scope.launch(ExceptionHandler()) {
                            val startDelay =
                                userPreferencesService
                                    .getCurrent()
                                    .appPreferences.interfacePreferences.screensaverPreference.startDelay.milliseconds
                            delay(startDelay)
                            Timber.v("state dim=%s", _state.value)
                            _state.update {
                                it.copy(dimActive = !it.paused)
                            }
                        }
                }
            }
        }

        /**
         * Immediately start the in-app screensaver
         */
        fun start() {
            _state.update {
                it.copy(
                    enabledTemp = true,
                    active = true,
                    dimActive = true,
                )
            }
        }

        /**
         * Immediately stop the in-app screensaver
         */
        fun stop(cancelJob: Boolean) {
            _state.update {
                it.copy(
                    enabledTemp = false,
                    active = false,
                    dimActive = false,
                )
            }
            if (cancelJob) {
                waitJob?.cancel()
                dimJob?.cancel()
            }
        }

        /**
         * Signal to keep the screen on such as during playback. While any [owner] keeps the
         * screen on, the in-app screensaver is paused; otherwise the OS is told to keep the
         * screen on.
         *
         * Runs synchronously so quick on/off calls (seeking, buffering, switching episodes)
         * can't be applied out of order.
         */
        fun keepScreenOn(
            keep: Boolean,
            owner: Any,
        ) {
            val anyKeep =
                synchronized(keepOnOwners) {
                    if (keep) keepOnOwners.add(owner) else keepOnOwners.remove(owner)
                    keepOnOwners.isNotEmpty()
                }
            val screensaverEnabled = state.value.enabled
            val dimEnabled = state.value.dimEnabled
            Timber.d(
                "Keep screen on: %s (any=%s), screensaverEnabled=%s",
                keep,
                anyKeep,
                screensaverEnabled,
            )
            if (screensaverEnabled || dimEnabled) {
                if (anyKeep) {
                    waitJob?.cancel()
                    dimJob?.cancel()
                }
                _state.update {
                    it.copy(
                        active = false,
                        dimActive = false,
                        paused = anyKeep,
                    )
                }
                if (!anyKeep) {
                    pulse()
                }
            }
            if (!screensaverEnabled) {
                // If in-app screensaver is not enabled, send keep screen on to the OS
                keepScreenOnInternal(anyKeep)
            }
        }

        private fun keepScreenOnInternal(keep: Boolean) {
            keepScreenOn.update { keep }
        }

        /**
         * Create a flow of items to show on the screensaver
         */
        fun createItemFlow(scope: CoroutineScope): Flow<ScreensaverItem?> =
            flow {
                val pager =
                    try {
                        createPager()
                    } catch (ex: Exception) {
                        Timber.e(ex, "Error creating pager for screensaver")
                        emit(ScreensaverItem.Error(ex))
                        return@flow
                    }
                Timber.v("Got %s items", pager.size)
                var index = 0
                if (pager.isEmpty()) {
                    emit(ScreensaverItem.Empty)
                } else {
                    val duration =
                        userPreferencesService
                            .getCurrent()
                            .appPreferences
                            .interfacePreferences.screensaverPreference.duration.milliseconds
                    while (true) {
                        try {
                            val item = pager.getBlocking(index)
                            Timber.v("Next index=%s, item=%s", index, item?.id)
                            if (item != null) {
                                val backdropUrl =
                                    if (item.type == BaseItemKind.PHOTO) {
                                        api.libraryApi.getDownloadUrl(item.id)
                                    } else {
                                        imageUrlService.getItemImageUrl(item, ImageType.BACKDROP)
                                    }
                                val title =
                                    if (item.type == BaseItemKind.PHOTO) {
                                        item.data.premiereDate?.let {
                                            formatDate(it.toLocalDate())
                                        }
                                    } else {
                                        item.title
                                    }
                                val logoUrl =
                                    imageUrlService.readableLogoUrl(
                                        item,
                                        imageUrlService.getItemImageUrl(item, ImageType.LOGO),
                                    )
                                if (backdropUrl != null) {
                                    val middle = loadMiddleBackdrop(backdropUrl)
                                    if (middle == null) {
                                        context.imageLoader
                                            .enqueue(
                                                ImageRequest
                                                    .Builder(context)
                                                    .data(backdropUrl)
                                                    .build(),
                                            ).job
                                            .await()
                                    }
                                    _currentItem.value = item
                                    emit(
                                        ScreensaverItem.CurrentItem(
                                            item,
                                            backdropUrl,
                                            logoUrl,
                                            title ?: "",
                                            middle,
                                        ),
                                    )
                                    delay(duration)
                                }
                            }
                        } catch (_: CancellationException) {
                            break
                        } catch (ex: Exception) {
                            Timber.e(ex, "Error fetching next item")
                            delay(duration)
                        }
                        index++
                        if (index > pager.lastIndex) index = 0
                    }
                }
            }.flowOn(WholphinDispatchers.Default).cancellable()

        /**
         * What a wide screen shows instead of the plain backdrop: the picture in the middle of the
         * screen with everything it needs loaded, the server's finished version when it has one.
         * Null when the plain backdrop is to be shown
         */
        private suspend fun loadMiddleBackdrop(backdropUrl: String): MiddleBackdrop? {
            // Only Jellyfin backdrops, and only on a screen with room beside the picture
            if (BackdropMaskService.parse(backdropUrl) == null) return null
            if (FluidLayout.screensaverMaskRequests(context).none { it.isCenter }) return null
            // Without a finished version from the server it is made here
            val mask = BrokenBackdropMasks.usable(backdropMaskService.forMiddleOfScreen(backdropUrl))
            return MiddleBackdrop.load(context, mask, backdropUrl, backdropService.extractColorsFromBackdrop(backdropUrl))
        }

        private suspend fun createPager(): ApiRequestPager<GetItemsRequest> {
            val prefs =
                userPreferencesService.flow
                    .first()
                    .appPreferences
                    .interfacePreferences.screensaverPreference
            val maxAge = prefs.maxAgeFilter.takeIf { it >= 0 }
            val itemTypes = prefs.itemTypesList.map { BaseItemKind.fromName(it) }
            val request =
                GetItemsRequest(
                    recursive = true,
                    includeItemTypes = itemTypes,
                    imageTypes = if (BaseItemKind.PHOTO in itemTypes) null else listOf(ImageType.BACKDROP),
                    sortBy = listOf(ItemSortBy.RANDOM),
                    maxOfficialRating = maxAge?.toString(),
                    hasParentalRating = maxAge?.let { true },
                )
            return ApiRequestPager(api, request, GetItemsRequestHandler, scope).init()
        }

        companion object {
            val enterAnimation = fadeIn(animationSpec = tween(durationMillis = 1000))
            val exitAnimation = fadeOut(animationSpec = tween(durationMillis = 500))
        }
    }

data class ScreensaverState(
    val enabled: Boolean,
    val enabledTemp: Boolean,
    val active: Boolean,
    val paused: Boolean,
    val dimEnabled: Boolean = false,
    val dimActive: Boolean = false,
) {
    val show get() = (enabled || enabledTemp) && active && !paused

    val showDim get() = dimEnabled && dimActive && !paused
}
