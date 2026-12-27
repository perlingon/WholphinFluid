package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.api.seerr.SeerrApiClient
import com.github.damontecres.wholphin.api.seerr.infrastructure.ClientException
import com.github.damontecres.wholphin.api.seerr.model.AuthJellyfinPostRequest
import com.github.damontecres.wholphin.api.seerr.model.AuthJellyfinQuickconnectAuthenticatePostRequest
import com.github.damontecres.wholphin.api.seerr.model.AuthLocalPostRequest
import com.github.damontecres.wholphin.api.seerr.model.PublicSettings
import com.github.damontecres.wholphin.api.seerr.model.User
import com.github.damontecres.wholphin.data.EncryptedString
import com.github.damontecres.wholphin.data.SeerrServerDao
import com.github.damontecres.wholphin.data.ServerRepository
import com.github.damontecres.wholphin.data.model.SeerrAuthMethod
import com.github.damontecres.wholphin.data.model.SeerrPermission
import com.github.damontecres.wholphin.data.model.SeerrPluginLogin
import com.github.damontecres.wholphin.data.model.SeerrPluginSettings
import com.github.damontecres.wholphin.data.model.SeerrServer
import com.github.damontecres.wholphin.data.model.SeerrUser
import com.github.damontecres.wholphin.data.model.hasPermission
import com.github.damontecres.wholphin.services.hilt.StandardOkHttpClient
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.setup.seerr.createSeerrApiUrl
import com.github.damontecres.wholphin.util.LoadingState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import org.jellyfin.sdk.model.api.ImageType
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Manages saves/loading Seerr servers from the local DB. Also will update the current [SeerrApi] as needed.
 */
@Singleton
class SeerrServerRepository
    @Inject
    constructor(
        private val seerrApi: SeerrApi,
        private val seerrServerDao: SeerrServerDao,
        private val serverRepository: ServerRepository,
        @param:StandardOkHttpClient private val okHttpClient: OkHttpClient,
    ) {
        private val _connection = MutableStateFlow<SeerrState>(SeerrState())
        val connection: StateFlow<SeerrState> = _connection

        val current: Flow<CurrentSeerr?> =
            _connection.map { (it.connection as? SeerrConnectionStatus.Success)?.current }
        val currentServer: Flow<SeerrServer?> =
            connection.map { (it.connection as? SeerrConnectionStatus.Success)?.current?.server }
        val currentUser: Flow<SeerrUser?> =
            connection.map { (it.connection as? SeerrConnectionStatus.Success)?.current?.user }
        val currentUserId: Flow<Int?> = current.map { it?.config?.id }

        /**
         * Whether Seerr integration is currently active of not
         */
        val active: Flow<Boolean> =
            connection.map { it.connection is SeerrConnectionStatus.Success && seerrApi.active }

        fun clear() {
            _connection.update { SeerrState() }
            seerrApi.update("", null)
        }

        fun error(
            server: SeerrServer,
            user: SeerrUser,
            exception: Exception,
        ) {
            _connection.update { it.copy(connection = SeerrConnectionStatus.Error(server, user, exception)) }
            seerrApi.update("", null)
        }

        suspend fun set(
            server: SeerrServer,
            user: SeerrUser,
            userConfig: SeerrUserConfig,
        ) {
            val publicSettings = seerrApi.api.settingsApi.settingsPublicGet()
            _connection.update {
                it.copy(
                    connection =
                        SeerrConnectionStatus.Success(CurrentSeerr(server, user, userConfig, publicSettings)),
                )
            }
        }

        /**
         * Refresh the current server's public settings and current user's config
         */
        suspend fun refreshSettings() {
            if (connection.value.connection is SeerrConnectionStatus.Success) {
                val userConfig = seerrApi.api.authApi.authMeGet()
                val publicSettings = seerrApi.api.settingsApi.settingsPublicGet()
                _connection.update {
                    if (it.connection is SeerrConnectionStatus.Success) {
                        it.copy(
                            connection =
                                SeerrConnectionStatus.Success(
                                    CurrentSeerr(
                                        it.connection.current.server,
                                        it.connection.current.user,
                                        userConfig,
                                        publicSettings,
                                    ),
                                ),
                        )
                    } else {
                        it
                    }
                }
            }
        }

        suspend fun addAndChangeServer(
            url: String,
            apiKey: String,
        ) {
            var server = seerrServerDao.getServer(url)
            if (server == null) {
                seerrServerDao.addServer(SeerrServer(url = url))
                server = seerrServerDao.getServer(url)
            }
            server?.server?.let { server ->
                serverRepository.currentUser?.let { jellyfinUser ->
                    // TODO test api key
                    val user =
                        SeerrUser(
                            jellyfinUserRowId = jellyfinUser.rowId,
                            serverId = server.id,
                            authMethod = SeerrAuthMethod.API_KEY,
                            username = null,
                            password = null,
                            credential = EncryptedString.of(apiKey),
                        )
                    seerrServerDao.addUser(user)

                    seerrApi.update(server.url, apiKey)
                    val userConfig = seerrApi.api.usersApi.authMeGet()
                    set(server, user, userConfig)
                }
            }
        }

        suspend fun addAndChangeServer(
            url: String,
            authMethod: SeerrAuthMethod,
            username: String,
            password: String,
        ) {
            var server = seerrServerDao.getServer(url)
            if (server == null) {
                seerrServerDao.addServer(SeerrServer(url = url))
                server = seerrServerDao.getServer(url)
            }
            server?.server?.let { server ->
                serverRepository.currentUser?.let { jellyfinUser ->
                    // TODO Need to update server early so that cookies are saved
                    seerrApi.update(server.url, null)
                    // The password arrives here as plain text from the login form, so it must not be
                    // decrypted (decrypting plain text fails and sends an empty password).
                    val userConfig = seerrLogin(seerrApi.api, authMethod, username, password)

                    val user =
                        SeerrUser(
                            jellyfinUserRowId = jellyfinUser.rowId,
                            serverId = server.id,
                            authMethod = authMethod,
                            username = username,
                            password = EncryptedString.of(password),
                            credential = null,
                        )
                    seerrServerDao.addUser(user)
                    set(server, user, userConfig)
                }
            }
        }

        /**
         * Log in to Seerr with Jellyfin Quick Connect and save the login for the current Jellyfin user.
         *
         * [onCode] gets each code Seerr hands out, so it can be shown on screen while waiting.
         */
        suspend fun addAndChangeServerQuickConnect(
            url: String,
            onCode: (String) -> Unit,
        ) {
            var server = seerrServerDao.getServer(url)
            if (server == null) {
                seerrServerDao.addServer(SeerrServer(url = url))
                server = seerrServerDao.getServer(url)
            }
            server?.server?.let { server ->
                serverRepository.currentUser?.let { jellyfinUser ->
                    // The session cookie is kept by the client, so log in on the client that will be used
                    seerrApi.update(server.url, null)
                    val userConfig = quickConnectLogin(seerrApi.api, autoApproveOnly = false, onCode = onCode)
                    val user =
                        SeerrUser(
                            jellyfinUserRowId = jellyfinUser.rowId,
                            serverId = server.id,
                            authMethod = SeerrAuthMethod.QUICK_CONNECT,
                            username = userConfig.username ?: userConfig.email ?: jellyfinUser.name,
                            password = null,
                            credential = null,
                        )
                    seerrServerDao.addUser(user)
                    set(server, user, userConfig)
                }
            }
        }

        /**
         * Check that [url] is a Seerr server that offers Quick Connect, without logging in
         */
        suspend fun testQuickConnect(url: String) {
            val api =
                SeerrApiClient(
                    createSeerrApiUrl(url),
                    null,
                    okHttpClient
                        .newBuilder()
                        .connectTimeout(2.seconds)
                        .readTimeout(6.seconds)
                        .build(),
                )
            api.authApi.authJellyfinQuickconnectInitiatePost()
        }

        /**
         * Sign in to Seerr with Jellyfin Quick Connect.
         *
         * Each code is first approved with this app's own Jellyfin login, which works when Seerr uses
         * the same Jellyfin server. Otherwise the code has to be approved in another Jellyfin app,
         * and this waits for that (a new code is fetched when one expires).
         *
         * @param autoApproveOnly fail instead of waiting when the app can't approve the code itself
         */
        suspend fun quickConnectLogin(
            client: SeerrApiClient,
            autoApproveOnly: Boolean,
            onCode: (String) -> Unit = {},
        ): User {
            while (true) {
                val initiated = client.authApi.authJellyfinQuickconnectInitiatePost()
                val code = initiated.code
                val secret = initiated.secret
                if (code.isNullOrBlank() || secret.isNullOrBlank()) {
                    throw IllegalStateException("Seerr did not return a Quick Connect code")
                }
                onCode.invoke(code)
                val autoApproved =
                    try {
                        serverRepository.authorizeQuickConnect(code)
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (ex: Exception) {
                        Timber.i(ex, "Could not approve the Seerr Quick Connect code with this app's Jellyfin login")
                        false
                    }
                if (!autoApproved && autoApproveOnly) {
                    throw IllegalStateException("Could not approve the Seerr Quick Connect code automatically")
                }
                var expired = false
                var errors = 0
                var checks = 0
                while (!expired) {
                    val authenticated =
                        try {
                            val status = client.authApi.authJellyfinQuickconnectCheckGet(secret)
                            errors = 0
                            status.authenticated == true
                        } catch (ex: CancellationException) {
                            throw ex
                        } catch (ex: ClientException) {
                            if (ex.statusCode == 404) {
                                // The code expired, fetch a new one
                                expired = true
                                false
                            } else {
                                throw ex
                            }
                        } catch (ex: Exception) {
                            // Same as Seerr's own login page: give up after 5 errors in a row
                            if (++errors >= 5) throw ex
                            false
                        }
                    if (authenticated) {
                        client.authApi.authJellyfinQuickconnectAuthenticatePost(
                            AuthJellyfinQuickconnectAuthenticatePostRequest(secret = secret),
                        )
                        return client.usersApi.authMeGet()
                    }
                    if (autoApproveOnly && ++checks >= 10) {
                        throw IllegalStateException("Seerr did not accept the approved Quick Connect code")
                    }
                    if (!expired) {
                        // Already approved codes should pass almost at once
                        delay(if (autoApproveOnly) 500.milliseconds else 2.seconds)
                    }
                }
                if (autoApproveOnly) {
                    throw IllegalStateException("Seerr Quick Connect code expired")
                }
            }
        }

        /**
         * The address of the Seerr server added most recently on this device, if any
         */
        suspend fun lastServerUrl(): String? =
            seerrServerDao
                .getServers()
                .maxByOrNull { it.server.id }
                ?.server
                ?.url
                ?.takeIf { it.isNotBlank() }

        suspend fun testConnection(
            authMethod: SeerrAuthMethod,
            url: String,
            username: String?,
            passwordOrApiKey: String,
        ): LoadingState {
            val apiKey = passwordOrApiKey.takeIf { authMethod == SeerrAuthMethod.API_KEY }
            val api =
                SeerrApiClient(
                    createSeerrApiUrl(url),
                    apiKey,
                    okHttpClient
                        .newBuilder()
                        .connectTimeout(2.seconds)
                        .readTimeout(6.seconds)
                        .build(),
                )
            seerrLogin(api, authMethod, username, passwordOrApiKey)
            return LoadingState.Success
        }

        suspend fun removeServerForCurrentUser(): Boolean {
            val user =
                when (val conn = connection.value.connection) {
                    SeerrConnectionStatus.NotConfigured -> return false
                    is SeerrConnectionStatus.Error -> conn.user
                    is SeerrConnectionStatus.Success -> conn.current.user
                }
            val rows = seerrServerDao.deleteUser(user)
            clear()
            return rows > 0
        }

        /**
         * Given the [SeerrPluginSettings], try to connect to the Seerr server
         *
         * @return true if successfully updated the SeerrApi and logged in
         */
        suspend fun usePluginProvidedServer(settings: SeerrPluginSettings): Boolean {
            val currentUser = serverRepository.currentUser ?: return false
            if (settings.serverUrl.isNotNullOrBlank() && settings.login != null && settings.login != SeerrPluginLogin.None) {
                val server =
                    SeerrServer(
                        id = -1,
                        url = settings.serverUrl,
                    )
                val user =
                    SeerrUser(
                        jellyfinUserRowId = currentUser.rowId,
                        serverId = server.id,
                        authMethod =
                            when (settings.login) {
                                is SeerrPluginLogin.ApiKey -> SeerrAuthMethod.API_KEY
                                is SeerrPluginLogin.Local -> SeerrAuthMethod.LOCAL
                            },
                        username =
                            when (settings.login) {
                                is SeerrPluginLogin.ApiKey -> null
                                is SeerrPluginLogin.Local -> settings.login.local.username
                            },
                        password = null,
                        credential = null,
                    )
                try {
                    val userConfig =
                        when (settings.login) {
                            is SeerrPluginLogin.ApiKey -> {
                                Timber.v("maybeAddPluginServer, using API key")
                                seerrApi.update(settings.serverUrl, settings.login.apiKey)
                                seerrLogin(seerrApi.api, SeerrAuthMethod.API_KEY, null, null)
                            }

                            is SeerrPluginLogin.Local -> {
                                Timber.v("maybeAddPluginServer, using local user")
                                seerrApi.update(settings.serverUrl, null)
                                seerrLogin(
                                    seerrApi.api,
                                    SeerrAuthMethod.LOCAL,
                                    settings.login.local.username,
                                    settings.login.local.password,
                                )
                            }

                            SeerrPluginLogin.None -> {
                                return false
                            }
                        }
                    // Success
                    _connection.update { it.copy(pluginProvided = true) }
                    set(server, user, userConfig)
                    return true
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    clear()
                    Timber.w(ex, "Error adding plugin provided seerr")
                    _connection.update {
                        it.copy(
                            pluginProvided = true,
                            connection = SeerrConnectionStatus.Error(server, user, ex),
                        )
                    }
                    return false
                }
            }
            return false
        }
    }

/**
 * A [SeerrUser] config
 */
typealias SeerrUserConfig = User

data class SeerrState(
    val connection: SeerrConnectionStatus = SeerrConnectionStatus.NotConfigured,
    val pluginProvided: Boolean = false,
)

sealed interface SeerrConnectionStatus {
    data object NotConfigured : SeerrConnectionStatus

    data class Error(
        val server: SeerrServer,
        val user: SeerrUser,
        val ex: Exception,
    ) : SeerrConnectionStatus

    data class Success(
        val current: CurrentSeerr,
    ) : SeerrConnectionStatus
}

data class CurrentSeerr(
    val server: SeerrServer,
    val user: SeerrUser,
    val config: SeerrUserConfig,
    val serverConfig: PublicSettings,
) {
    val requestMovieEnabled: Boolean
        get() = config.hasPermission(SeerrPermission.REQUEST_MOVIE)
    val request4kMovieEnabled: Boolean
        get() =
            (serverConfig.movie4kEnabled ?: false) &&
                config.hasPermission(SeerrPermission.REQUEST_4K_MOVIE)

    val requestTvEnabled: Boolean
        get() = config.hasPermission(SeerrPermission.REQUEST_TV)
    val request4kTvEnabled: Boolean
        get() =
            (serverConfig.series4kEnabled ?: false) &&
                config.hasPermission(SeerrPermission.REQUEST_4K_TV)
}

suspend fun seerrLogin(
    client: SeerrApiClient,
    authMethod: SeerrAuthMethod,
    username: String?,
    password: String?,
): User =
    when (authMethod) {
        SeerrAuthMethod.LOCAL -> {
            client.authApi.authLocalPost(
                AuthLocalPostRequest(
                    email = username ?: "",
                    password = password ?: "",
                ),
            )
            client.usersApi.authMeGet()
        }

        SeerrAuthMethod.JELLYFIN -> {
            client.authApi.authJellyfinPost(
                AuthJellyfinPostRequest(
                    username = username ?: "",
                    password = password ?: "",
                ),
            )
            client.usersApi.authMeGet()
        }

        SeerrAuthMethod.API_KEY,
        SeerrAuthMethod.QUICK_CONNECT,
        -> {
            // Quick Connect logs in with SeerrServerRepository.quickConnectLogin; this only works
            // while the session cookie from that login is still there
            client.usersApi.authMeGet()
        }
    }

fun CurrentSeerr?.imageUrlBuilder(
    imageType: ImageType,
    path: String?,
): String? {
    if (this == null) return null
    val cacheImages = serverConfig.cacheImages == true
    val base =
        if (cacheImages) {
            server.url.removeSuffix("/") + "/imageproxy/tmdb"
        } else {
            "https://image.tmdb.org"
        }
    val prefix =
        when (imageType) {
            ImageType.PRIMARY -> "/t/p/w500"
            ImageType.BACKDROP -> "/t/p/w1920_and_h1080_multi_faces"
            else -> throw IllegalArgumentException("Image type not supported: $imageType")
        }
    return "${base}${prefix}$path"
}
