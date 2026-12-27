package com.github.damontecres.wholphin.ui.setup.seerr

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.api.seerr.infrastructure.ClientException
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.SeerrAuthMethod
import com.github.damontecres.wholphin.services.SeerrServerRepository
import com.github.damontecres.wholphin.services.SeerrService
import com.github.damontecres.wholphin.services.ServerPluginApi
import com.github.damontecres.wholphin.ui.launchIO
import com.github.damontecres.wholphin.ui.showToast
import com.github.damontecres.wholphin.util.LoadingState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import jakarta.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import timber.log.Timber

@HiltViewModel
class SwitchSeerrViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val seerrServerRepository: SeerrServerRepository,
        private val seerrService: SeerrService,
        private val serverRepository: ServerRepository,
        private val serverPluginApi: ServerPluginApi,
    ) : ViewModel() {
        val currentUser = serverRepository.currentUserFlow
        val currentSeerrServer = seerrServerRepository.currentServer

        private val _state = MutableStateFlow<SwitchSeerrState>(SwitchSeerrState())
        val state: StateFlow<SwitchSeerrState> = _state

        init {
            viewModelScope.launchIO {
                try {
                    val pluginUrl =
                        if (serverRepository.serverPluginInstalled.value) {
                            try {
                                serverPluginApi.fetchSeerrSettings()?.serverUrl
                            } catch (ex: CancellationException) {
                                throw ex
                            } catch (ex: Exception) {
                                Timber.e(ex, "Error fetching seerr settings")
                                null
                            }
                        } else {
                            null
                        }
                    val url =
                        pluginUrl?.takeIf { it.isNotBlank() }
                            ?: seerrServerRepository.lastServerUrl()
                            ?: guessSeerrUrl(serverRepository.currentServer?.url)
                    _state.update { it.copy(initialUrl = url) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.e(ex, "Error finding an initial seerr url")
                } finally {
                    _state.update { it.copy(loading = LoadingState.Success) }
                }
            }
        }

        fun submitServer(
            url: String,
            username: String,
            passwordOrApiKey: String,
            authMethod: SeerrAuthMethod,
        ) {
            viewModelScope.launchIO {
                _state.update { it.copy(serverConnectionStatus = LoadingState.Loading) }
                val urls =
                    try {
                        createUrls(url)
                    } catch (ex: IllegalArgumentException) {
                        showToast(context, "Invalid URL")
                        _state.update {
                            it.copy(
                                serverConnectionStatus =
                                    LoadingState.Error(
                                        "Invalid URL",
                                        ex,
                                    ),
                            )
                        }
                        return@launchIO
                    }
                Timber.v("Urls to try: %s", urls)
                val results = mutableMapOf<HttpUrl, LoadingState>()
                for (url in urls) {
                    Timber.d("Trying %s", url)
                    try {
                        seerrServerRepository.testConnection(
                            authMethod = authMethod,
                            url = url.toString(),
                            username = username.takeIf { authMethod != SeerrAuthMethod.API_KEY },
                            passwordOrApiKey = passwordOrApiKey,
                        )
                        results[url] = LoadingState.Success
                        break
                    } catch (ex: ClientException) {
                        Timber.w(ex, "ClientException logging in %s", url)
                        if (ex.statusCode == 401 || ex.statusCode == 403) {
                            showToast(context, "Invalid credentials")
                            results[url] = LoadingState.Error("Invalid credentials", ex)
                        } else {
                            results[url] = LoadingState.Error("Could not connect with URL")
                        }
                    } catch (ex: Exception) {
                        Timber.w(ex, "ClientException logging in %s", url)
                        results[url] = LoadingState.Error(ex)
                    }
                }
                val result = results.filter { (url, state) -> state is LoadingState.Success }
                if (result.isNotEmpty()) {
                    val url = result.keys.first()
                    try {
                        when (authMethod) {
                            SeerrAuthMethod.LOCAL,
                            SeerrAuthMethod.JELLYFIN,
                            -> {
                                seerrServerRepository.addAndChangeServer(
                                    url.toString(),
                                    authMethod,
                                    username,
                                    passwordOrApiKey,
                                )
                            }

                            SeerrAuthMethod.API_KEY -> {
                                seerrServerRepository.addAndChangeServer(
                                    url.toString(),
                                    passwordOrApiKey,
                                )
                            }

                            // Handled by submitQuickConnect
                            SeerrAuthMethod.QUICK_CONNECT -> {}
                        }
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (ex: Exception) {
                        // Without this the spinner never ends when saving/logging in fails
                        Timber.w(ex, "Error saving seerr server %s", url)
                        seerrServerRepository.clear()
                        val message =
                            if (ex is ClientException && (ex.statusCode == 401 || ex.statusCode == 403)) {
                                "Invalid credentials"
                            } else {
                                "Could not log in: ${ex.localizedMessage ?: ex.javaClass.simpleName}"
                            }
                        showToast(context, message)
                        _state.update { it.copy(serverConnectionStatus = LoadingState.Error(message, ex)) }
                        return@launchIO
                    }
                    _state.update { it.copy(serverConnectionStatus = LoadingState.Success) }
                } else {
                    val message =
                        results
                            .map { (url, state) ->
                                val s = state as? LoadingState.Error
                                "$url - ${s?.localizedMessage}"
                            }.joinToString("\n")
                    showToast(context, "Could not connect")
                    _state.update { it.copy(serverConnectionStatus = LoadingState.Error(message)) }
                }
            }
        }

        private var quickConnectJob: Job? = null

        /**
         * Log in with Jellyfin Quick Connect. The code shows up in [SwitchSeerrState.quickConnectCode].
         */
        fun submitQuickConnect(url: String) {
            quickConnectJob?.cancel()
            quickConnectJob =
                viewModelScope.launchIO {
                    _state.update {
                        it.copy(serverConnectionStatus = LoadingState.Loading, quickConnectCode = null)
                    }
                    val urls =
                        try {
                            createUrls(url)
                        } catch (ex: IllegalArgumentException) {
                            showToast(context, "Invalid URL")
                            _state.update {
                                it.copy(serverConnectionStatus = LoadingState.Error("Invalid URL", ex))
                            }
                            return@launchIO
                        }
                    // Find the address that answers as a Seerr server with Quick Connect
                    var errorMessage: String? = null
                    val workingUrl =
                        urls.firstOrNull { candidate ->
                            try {
                                seerrServerRepository.testQuickConnect(candidate.toString())
                                true
                            } catch (ex: CancellationException) {
                                throw ex
                            } catch (ex: ClientException) {
                                Timber.w(ex, "Quick Connect not available at %s", candidate)
                                if (ex.statusCode == 403) {
                                    errorMessage = "Quick Connect is not available on this Seerr server"
                                }
                                false
                            } catch (ex: Exception) {
                                Timber.w(ex, "Could not reach %s", candidate)
                                false
                            }
                        }
                    if (workingUrl == null) {
                        val message = errorMessage ?: "Could not connect"
                        showToast(context, message)
                        _state.update { it.copy(serverConnectionStatus = LoadingState.Error(message)) }
                        return@launchIO
                    }
                    try {
                        seerrServerRepository.addAndChangeServerQuickConnect(workingUrl.toString()) { code ->
                            _state.update { it.copy(quickConnectCode = code) }
                        }
                        _state.update {
                            it.copy(serverConnectionStatus = LoadingState.Success, quickConnectCode = null)
                        }
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (ex: Exception) {
                        Timber.w(ex, "Quick Connect login to %s failed", workingUrl)
                        seerrServerRepository.clear()
                        val message =
                            if (ex is ClientException && (ex.statusCode == 401 || ex.statusCode == 403)) {
                                "Access denied"
                            } else {
                                "Could not log in: ${ex.localizedMessage ?: ex.javaClass.simpleName}"
                            }
                        showToast(context, message)
                        _state.update {
                            it.copy(
                                serverConnectionStatus = LoadingState.Error(message, ex),
                                quickConnectCode = null,
                            )
                        }
                    }
                }
        }

        fun cancelQuickConnect() {
            quickConnectJob?.cancel()
            quickConnectJob = null
            _state.update {
                it.copy(
                    quickConnectCode = null,
                    serverConnectionStatus =
                        if (it.serverConnectionStatus == LoadingState.Loading) {
                            LoadingState.Pending
                        } else {
                            it.serverConnectionStatus
                        },
                )
            }
        }

        fun removeServer() {
            viewModelScope.launchIO {
                val result = seerrServerRepository.removeServerForCurrentUser()
                if (!result) {
                    showToast(context, "Could not remove server")
                }
            }
        }

        fun retryServerFromPlugin() {
            viewModelScope.launchIO {
                val settings = serverPluginApi.fetchSeerrSettings()
                if (settings != null) {
                    val result = seerrServerRepository.usePluginProvidedServer(settings)
                    if (!result) {
                        showToast(context, context.getString(R.string.voice_error_server))
                    }
                } else {
                    seerrServerRepository.clear()
                }
            }
        }

        fun resetStatus() {
            _state.update { it.copy(serverConnectionStatus = LoadingState.Pending) }
        }
    }

data class SwitchSeerrState(
    val loading: LoadingState = LoadingState.Pending,
    val serverConnectionStatus: LoadingState = LoadingState.Pending,
    val initialUrl: String? = null,
    /** The Quick Connect code to show while waiting for it to be approved */
    val quickConnectCode: String? = null,
)

/**
 * Guess the Seerr address from the Jellyfin server address: same host, Seerr's default port 5055.
 * Only used to prefill the login form; the user can change it.
 */
fun guessSeerrUrl(jellyfinUrl: String?): String? =
    try {
        jellyfinUrl
            ?.takeIf { it.isNotBlank() }
            ?.toHttpUrl()
            ?.newBuilder()
            ?.scheme("http")
            ?.port(5055)
            ?.encodedPath("/")
            ?.query(null)
            ?.build()
            ?.toString()
    } catch (ex: IllegalArgumentException) {
        null
    }

fun createUrls(url: String): List<HttpUrl> {
    val urls = mutableListOf<HttpUrl>()
    if (url.startsWith("http://") || url.startsWith("https://")) {
        val httpUrl = url.toHttpUrl()
        urls.add(httpUrl)
        if (HttpUrl.defaultPort(httpUrl.scheme) == httpUrl.port) {
            urls.add(httpUrl.newBuilder().port(5055).build())
        }
    } else {
        val httpUrl = "http://$url".toHttpUrl()
        urls.add(httpUrl)
        if (httpUrl.port == 80) {
            urls.add(httpUrl.newBuilder().scheme("https").build())
            urls.add(httpUrl.newBuilder().port(5055).build())
            urls.add(
                httpUrl
                    .newBuilder()
                    .scheme("https")
                    .port(5055)
                    .build(),
            )
        } else {
            urls.add(httpUrl.newBuilder().scheme("https").build())
        }
    }
    return urls
}

fun createSeerrApiUrl(url: String): String =
    if (url.isBlank()) {
        url
    } else if (url.endsWith("/api/v1") || url.endsWith("/api/v1/")) {
        url
    } else {
        url
            .toHttpUrl()
            .newBuilder()
            .addPathSegment("api")
            .addPathSegment("v1")
            .build()
            .toString()
    }

fun migrateSeerrUrl(url: String): String {
    var url = url.removeSuffix("/api/v1/").removeSuffix("/api/v1")
    if (!url.endsWith("/")) url += "/"
    return url
}
