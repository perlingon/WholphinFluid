package com.github.damontecres.wholphin.ui.detail.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.api.seerr.model.MovieDetails
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.DiscoverRating
import com.github.damontecres.wholphin.data.model.LocalTrailer
import com.github.damontecres.wholphin.data.model.RemoteTrailer
import com.github.damontecres.wholphin.data.model.SeerrAvailability
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.data.model.SeerrPermission
import com.github.damontecres.wholphin.data.model.Trailer
import com.github.damontecres.wholphin.data.model.canRequestMovies
import com.github.damontecres.wholphin.data.model.hasPermission
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.SeerrUserConfig
import com.github.damontecres.wholphin.services.TrailerService
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.cards.ItemCardImageType
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.LoadingPage
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.util.DataLoadingState
import org.jellyfin.sdk.model.api.BaseItemKind

@Composable
fun DiscoverMovieDetails(
    preferences: UserPreferences,
    destination: Destination.DiscoveredItem,
    modifier: Modifier = Modifier,
    viewModel: DiscoverMovieViewModel =
        hiltViewModel<DiscoverMovieViewModel, DiscoverMovieViewModel.Factory>(
            creationCallback = { it.create(destination.item) },
        ),
) {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.init()
        onPauseOrDispose { }
    }
    val state by viewModel.state.collectAsState()
    val userConfig by viewModel.userConfig.collectAsState(null)
    val requestEnabled by viewModel.requestEnabled.collectAsState(false)
    val request4kEnabled by viewModel.request4kEnabled.collectAsState(false)

    var showRequestDialog by remember { mutableStateOf(false) }

    when (val st = state.movie) {
        is DataLoadingState.Error -> {
            ErrorMessage(st, modifier)
        }

        DataLoadingState.Loading,
        DataLoadingState.Pending,
        -> {
            LoadingPage(modifier)
        }

        is DataLoadingState.Success<MovieDetails> -> {
            val movie = st.data
            DiscoverMovieDetailsContent(
                preferences = preferences,
                movie = movie,
                userConfig = userConfig,
                rating = state.rating,
                canCancel = state.canCancelRequest,
                posterUrl = destination.item.posterUrl,
                people = state.people,
                crew = state.crew,
                trailers = state.trailers,
                similar = state.similar,
                recommended = state.recommended,
                franchise = state.franchise,
                backdropUrls = state.backdrops,
                requestOnClick = {
                    viewModel.requestOnClick()
                    showRequestDialog = true
                },
                cancelOnClick = {
                    movie.id?.let { viewModel.cancelRequest(it) }
                },
                onClickItem = { index, item ->
                    viewModel.navigateTo(Destination.DiscoveredItem(item))
                },
                onClickPerson = { item ->
                    viewModel.navigateTo(Destination.DiscoveredItem(item))
                },
                goToOnClick = {
                    viewModel.goTo(movie.mediaInfo, BaseItemKind.MOVIE)
                },
                moreOnClick = {},
                onLongClickPerson = { index, person -> },
                onLongClickSimilar = { index, similar ->
                },
                trailerOnClick = {
                    TrailerService.onClick(
                        context,
                        it,
                        viewModel::navigateTo,
                        preferences.appPreferences.interfacePreferences.trailerApp,
                    )
                },
                toggleBlocklistOnClick = {
                    viewModel.toggleBlocklist()
                },
                modifier = modifier,
            )
            if (showRequestDialog) {
                RequestMovieDialog(
                    loading = state.profileLoading,
                    data = state.requestData,
                    requestEnabled = requestEnabled,
                    request4kEnabled = request4kEnabled,
                    movie = movie,
                    onSubmit = {
                        viewModel.request(it)
                        showRequestDialog = false
                    },
                    onDismissRequest = { showRequestDialog = false },
                )
            }
        }
    }
}

@Composable
fun DiscoverMovieDetailsContent(
    preferences: UserPreferences,
    userConfig: SeerrUserConfig?,
    movie: MovieDetails,
    posterUrl: String?,
    rating: DiscoverRating?,
    canCancel: Boolean,
    people: List<DiscoverItem>,
    crew: List<DiscoverItem>,
    trailers: List<Trailer>,
    similar: List<DiscoverItem>,
    recommended: List<DiscoverItem>,
    // The film series, this movie included; cards show which are already in the library
    franchise: List<DiscoverItem>,
    // Up to five backdrops, for the thumbnails and the slideshow
    backdropUrls: List<String>,
    requestOnClick: () -> Unit,
    cancelOnClick: () -> Unit,
    trailerOnClick: (Trailer) -> Unit,
    goToOnClick: () -> Unit,
    moreOnClick: () -> Unit,
    onClickItem: (Int, DiscoverItem) -> Unit,
    onClickPerson: (DiscoverItem) -> Unit,
    onLongClickPerson: (Int, DiscoverItem) -> Unit,
    onLongClickSimilar: (Int, DiscoverItem) -> Unit,
    toggleBlocklistOnClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val availability = SeerrAvailability.from(movie.mediaInfo?.status) ?: SeerrAvailability.UNKNOWN
    val canRequest = userConfig.canRequestMovies
    val canManageBlocklist = userConfig.hasPermission(SeerrPermission.MANAGE_BLOCKLIST)
    val text = rememberDiscoverMovieText(movie, rating)
    // The slide the slideshow is open on: 0 the text, 1 and up the backdrops
    var slideshowStart by remember { mutableStateOf<Int?>(null) }
    DiscoverDetailsLayout(
        front = { frontModifier, buttonsModifier, onFocusChanged ->
            DiscoverFrontPage(
                type = SeerrItemType.MOVIE,
                text = text,
                showLogo = preferences.appPreferences.interfacePreferences.showLogos,
                posterUrl = posterUrl,
                backdropUrls = backdropUrls,
                buttons = { mod ->
                    ExpandableDiscoverButtons(
                        availability = availability,
                        requestOnClick = requestOnClick,
                        cancelOnClick = cancelOnClick,
                        moreOnClick = moreOnClick,
                        goToOnClick = goToOnClick,
                        toggleBlocklistOnClick = toggleBlocklistOnClick,
                        canManageBlocklist = canManageBlocklist,
                        buttonOnFocusChanged = onFocusChanged,
                        canRequest = canRequest,
                        canCancel = canCancel,
                        trailers = trailers,
                        trailerOnClick = trailerOnClick,
                        // Room for the focused button to grow, moved back so the button
                        // lines up with the text, as on the movie page
                        startPadding = Spacing.sm,
                        modifier =
                            mod
                                .then(buttonsModifier)
                                .offset(x = -Spacing.sm),
                    )
                },
                onOpenSlide = { slideshowStart = it },
                onFocusChanged = onFocusChanged,
                modifier = frontModifier,
            )
        },
        firstRow =
            franchise.takeIf { it.isNotEmpty() }?.let {
                @Composable { rowModifier: Modifier ->
                    DiscoverItemRow(
                        title = stringResource(R.string.same_franchise),
                        items = franchise,
                        onClickItem = { index, item ->
                            if (item.id != movie.id) onClickItem.invoke(index, item)
                        },
                        onLongClickItem = onLongClickSimilar,
                        modifier = rowModifier,
                    )
                }
            },
        cast = people,
        crew = crew,
        similar = similar,
        recommended = recommended,
        onClickItem = onClickItem,
        onClickPerson = onClickPerson,
        onLongClickPerson = onLongClickPerson,
        onLongClickSimilar = onLongClickSimilar,
        modifier = modifier,
    )
    slideshowStart?.let { start ->
        DiscoverSlideshow(
            text = text,
            backdropUrls = backdropUrls,
            startSlide = start,
            onDismissRequest = { slideshowStart = null },
        )
    }
}

@Composable
fun TrailerRow(
    trailers: List<Trailer>,
    onClickTrailer: (Trailer) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.trailers_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        LazyRow(
            state = state,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRestorer(firstFocus),
        ) {
            itemsIndexed(trailers) { index, item ->
                val cardModifier =
                    if (index == 0) {
                        Modifier.focusRequester(firstFocus)
                    } else {
                        Modifier
                    }
                when (item) {
                    is LocalTrailer -> {
                        SeasonCard(
                            item = item.baseItem,
                            onClick = { onClickTrailer.invoke(item) },
                            onLongClick = {},
                            imageHeight = Cards.height2x3,
                            imageWidth = Dp.Unspecified,
                            showImageOverlay = false,
                            modifier = cardModifier,
                        )
                    }

                    is RemoteTrailer -> {
                        val subtitle =
                            when (item.url.toUri().host) {
                                "youtube.com", "www.youtube.com" -> "YouTube"
                                else -> null
                            }
                        SeasonCard(
                            type = ItemCardImageType.UNKNOWN,
                            title = item.name,
                            subtitle = subtitle,
                            name = item.name,
                            imageUrl = null,
                            isFavorite = false,
                            isPlayed = false,
                            unplayedItemCount = 0,
                            playedPercentage = 0.0,
                            numberOfVersions = -1,
                            onClick = { onClickTrailer.invoke(item) },
                            onLongClick = {},
                            modifier = cardModifier,
                            showImageOverlay = false,
                            imageHeight = Cards.height2x3,
                            imageWidth = Dp.Unspecified,
                        )
                    }
                }
            }
        }
    }
}
