package com.github.damontecres.wholphin.ui.detail.movie

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.ExtrasItem
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.Person
import com.github.damontecres.wholphin.data.model.Trailer
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.TrailerService
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.RequestOrRestoreFocus
import com.github.damontecres.wholphin.ui.cards.ChapterRow
import com.github.damontecres.wholphin.ui.cards.ExtrasRow
import com.github.damontecres.wholphin.ui.cards.ItemRow
import com.github.damontecres.wholphin.ui.cards.PersonRow
import com.github.damontecres.wholphin.ui.cards.ResumeThumbnail
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.cards.splitCastAndCrew
import com.github.damontecres.wholphin.ui.components.ContextMenu
import com.github.damontecres.wholphin.ui.components.ContextMenuActions
import com.github.damontecres.wholphin.ui.components.ContextMenuDialog
import com.github.damontecres.wholphin.ui.components.DetailRowsGroup
import com.github.damontecres.wholphin.ui.components.DialogItem
import com.github.damontecres.wholphin.ui.components.DialogPopup
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.ExpandablePlayButtons
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.InCollectionsRow
import com.github.damontecres.wholphin.ui.components.LoadingPage
import com.github.damontecres.wholphin.ui.components.Optional
import com.github.damontecres.wholphin.ui.components.PersonContextActions
import com.github.damontecres.wholphin.ui.components.bleedToScreenEdges
import com.github.damontecres.wholphin.ui.components.pageSidePadding
import com.github.damontecres.wholphin.ui.components.pageStartPadding
import com.github.damontecres.wholphin.ui.data.AddPlaylistViewModel
import com.github.damontecres.wholphin.ui.data.ChooseVersionParams
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialog
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialogInfo
import com.github.damontecres.wholphin.ui.detail.PlaylistDialog
import com.github.damontecres.wholphin.ui.discover.DiscoverRow
import com.github.damontecres.wholphin.ui.discover.DiscoverRowData
import com.github.damontecres.wholphin.ui.letNotEmpty
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.rememberInt
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.util.ResStringProvider
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.DiscoverRequestType
import com.github.damontecres.wholphin.util.ExceptionHandler
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.extensions.ticks
import org.jellyfin.sdk.model.serializer.toUUID
import java.util.UUID
import kotlin.time.Duration

@Composable
fun MovieDetails(
    preferences: UserPreferences,
    destination: Destination.MediaItem,
    modifier: Modifier = Modifier,
    viewModel: MovieViewModel =
        hiltViewModel<MovieViewModel, MovieViewModel.Factory>(
            creationCallback = { it.create(destination.itemId) },
        ),
    playlistViewModel: AddPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.init()
        onPauseOrDispose { }
    }
    val state by viewModel.state.collectAsState()

    var overviewDialog by remember { mutableStateOf<ItemDetailsDialogInfo?>(null) }
    var showContextMenu by remember { mutableStateOf<ContextMenu?>(null) }
    var showPlaylistDialog by remember { mutableStateOf<Optional<UUID>>(Optional.absent()) }
    val playlistState by playlistViewModel.playlistState.collectAsState()

    val userDto by viewModel.serverRepository.currentUserDtoFlow.collectAsState(null)
    val preferredSubtitleLanguage = userDto?.configuration?.subtitleLanguagePreference

    val contextActions =
        remember {
            ContextMenuActions(
                navigateTo = viewModel::navigateTo,
                onClickWatch = viewModel::setWatched,
                onClickFavorite = viewModel::setFavorite,
                onClickAddPlaylist = { itemId ->
                    playlistViewModel.loadPlaylists()
                    showPlaylistDialog.makePresent(itemId)
                },
                onSendMediaInfo = viewModel.serverReportService::sendMediaReportFor,
                onDeleteItem = viewModel::deleteItem,
                onChooseVersion = { item, source ->
                    viewModel.savePlayVersion(
                        item,
                        source.id!!.toUUID(),
                    )
                },
                onChooseTracks = { result ->
                    viewModel.saveTrackSelection(
                        result.item,
                        result.itemPlayback,
                        result.trackIndex,
                        result.streamType,
                    )
                },
                onShowOverview = { overviewDialog = ItemDetailsDialogInfo(it) },
                onClearChosenStreams = { viewModel.clearChosenStreams(it) },
            )
        }

    when (val s = state.loading) {
        is DataLoadingState.Error -> {
            ErrorMessage(s, modifier)
        }

        DataLoadingState.Loading,
        DataLoadingState.Pending,
        -> {
            LoadingPage(modifier)
        }

        is DataLoadingState.Success -> {
            val unknownStr = stringResource(R.string.unknown)
            val movie by rememberUpdatedState(s.data)
            val chosenStreams by rememberUpdatedState(state.chosenStreams)
            LifecycleResumeEffect(destination.itemId) {
                viewModel.maybePlayThemeSong(destination.itemId)
                onPauseOrDispose {
                    viewModel.release()
                }
            }
            MovieDetailsContent(
                preferences = preferences,
                movie = movie,
                state = state,
                onClickItem = { index, item ->
                    viewModel.navigateTo(item.destination())
                },
                onClickPerson = {
                    viewModel.navigateTo(
                        Destination.MediaItem(
                            it.id,
                            BaseItemKind.PERSON,
                        ),
                    )
                },
                playOnClick = {
                    viewModel.navigateTo(
                        Destination.Playback(
                            movie.id,
                            it.inWholeMilliseconds,
                        ),
                    )
                },
                overviewOnClick = {
                    // The full plot from Media Insights when it has one
                    overviewDialog =
                        ItemDetailsDialogInfo(movie).let { info ->
                            state.insights?.plotLong?.let { info.copy(overview = it) } ?: info
                        }
                },
                moreOnClick = {
                    showContextMenu =
                        ContextMenu.ForBaseItem(
                            fromLongClick = false,
                            item = movie,
                            chosenStreams = chosenStreams,
                            showGoTo = false,
                            showStreamChoices = true,
                            canDelete = state.canDelete,
                            canRemoveContinueWatching = false,
                            canRemoveNextUp = false,
                            actions = contextActions,
                        )
                },
                watchOnClick = {
                    viewModel.setWatched(movie.id, !movie.played)
                },
                setPlayed = { viewModel.setWatched(movie.id, it) },
                favoriteOnClick = {
                    viewModel.setFavorite(movie.id, !movie.favorite)
                },
                onLongClickPerson = { index, person ->
                    showContextMenu =
                        ContextMenu.ForPerson(
                            fromLongClick = true,
                            person = person,
                            actions =
                                PersonContextActions(
                                    navigateTo = viewModel::navigateTo,
                                    onClickFavorite = viewModel::setFavorite,
                                ),
                        )
                },
                onLongClickItem = { _, similar ->
                    showContextMenu =
                        ContextMenu.ForBaseItem(
                            fromLongClick = true,
                            item = similar,
                            chosenStreams = null,
                            showGoTo = true,
                            showStreamChoices = false,
                            canDelete = false,
                            canRemoveContinueWatching = false,
                            canRemoveNextUp = false,
                            actions = contextActions,
                        )
                },
                trailerOnClick = {
                    TrailerService.onClick(context, it, viewModel::navigateTo)
                },
                onClickExtra = { index, extra ->
                    viewModel.navigateTo(extra.destination)
                },
                onClickDiscover = { index, item ->
                    viewModel.navigateTo(item.destination)
                },
                canDelete = state.canDelete,
                onConfirmDelete = { state.movie?.let { viewModel.deleteItem(it) } },
                onChooseVersion = { contextActions.onChooseVersion.invoke(movie, it) },
                modifier = modifier,
            )
        }
    }
    showContextMenu?.let { contextMenu ->
        ContextMenuDialog(
            onDismissRequest = { showContextMenu = null },
            getMediaSource = viewModel.streamChoiceService::chooseSource,
            contextMenu = contextMenu,
            preferredSubtitleLanguage = preferredSubtitleLanguage,
        )
    }
    overviewDialog?.let { info ->
        ItemDetailsDialog(
            info = info,
            showFilePath =
                userDto
                    ?.policy
                    ?.isAdministrator == true,
            onDismissRequest = { overviewDialog = null },
        )
    }
    showPlaylistDialog.compose { itemId ->
        PlaylistDialog(
            title = stringResource(R.string.add_to_playlist),
            state = playlistState,
            onDismissRequest = { showPlaylistDialog.makeAbsent() },
            onClick = {
                playlistViewModel.addToPlaylist(it.id, itemId)
                showPlaylistDialog.makeAbsent()
            },
            createEnabled = true,
            onCreatePlaylist = {
                playlistViewModel.createPlaylistAndAddItem(it, itemId)
                showPlaylistDialog.makeAbsent()
            },
            onSearch = playlistViewModel::loadPlaylists,
            elevation = 3.dp,
        )
    }
}

private const val HEADER_ROW = 0
private const val INSIGHTS_ROW = HEADER_ROW + 1
private const val OVERVIEW_ROW = INSIGHTS_ROW + 1
private const val PEOPLE_ROW = OVERVIEW_ROW + 1
private const val CREW_ROW = PEOPLE_ROW + 1
private const val TRAILER_ROW = CREW_ROW + 1
private const val CHAPTER_ROW = TRAILER_ROW + 1
private const val EXTRAS_ROW = CHAPTER_ROW + 1
private const val COLLECTIONS_ROW = EXTRAS_ROW + 1
private const val SIMILAR_ROW = COLLECTIONS_ROW + 1
private const val DISCOVER_ROW = SIMILAR_ROW + 1
private const val DIRECTOR_ROW = DISCOVER_ROW + 1
private const val FRANCHISE_ROW = DIRECTOR_ROW + 1

// The "More movies with <actor>" row
private const val ACTOR_ROW = FRANCHISE_ROW + 1

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MovieDetailsContent(
    preferences: UserPreferences,
    movie: BaseItem,
    state: MovieState,
    playOnClick: (Duration) -> Unit,
    trailerOnClick: (Trailer) -> Unit,
    overviewOnClick: () -> Unit,
    watchOnClick: () -> Unit,
    // Played (true) or reset to not started (false)
    setPlayed: (Boolean) -> Unit,
    favoriteOnClick: () -> Unit,
    moreOnClick: () -> Unit,
    onClickItem: (Int, BaseItem) -> Unit,
    onClickPerson: (Person) -> Unit,
    onLongClickPerson: (Int, Person) -> Unit,
    onLongClickItem: (Int, BaseItem) -> Unit,
    onClickExtra: (Int, ExtrasItem) -> Unit,
    onClickDiscover: (Int, DiscoverItem) -> Unit,
    canDelete: Boolean,
    onConfirmDelete: () -> Unit,
    onChooseVersion: (MediaSourceInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var position by rememberInt(0)
    val focusRequesters = remember { List(ACTOR_ROW + 1) { FocusRequester() } }
    val dto = movie.data
    val resumePosition = dto.userData?.playbackPositionTicks?.ticks ?: Duration.ZERO

    // The page itself decides where it scrolls while focus is in the first screen or on the
    // consensus: the first screen stays put, and the consensus card goes to the top. Further down,
    // the rows scroll the usual way
    val listState = rememberLazyListState()
    var firstScreenHasFocus by remember { mutableStateOf(false) }
    var consensusHasFocus by remember { mutableStateOf(false) }
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val bringIntoViewSpec =
        remember(defaultBringIntoViewSpec) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float =
                    if (firstScreenHasFocus || consensusHasFocus) {
                        0f
                    } else {
                        defaultBringIntoViewSpec.calculateScrollDistance(offset, size, containerSize)
                    }
            }
        }

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    // Tuning value, kept local so Live Edit picks it up: when the logo, details and stream labels
    // are taller than this, the plot under them gets two lines instead of three
    val headerMaxHeight = 160.dp
    // Space between the sections after the cast and crew rows (those keep the rows' spacing)
    val sectionSpacing = Spacing.xl
    // How far the page moves up when the insights get focus, a hint that there is more below.
    // The poster starts 64 dp below the first screen, so keep this under that
    val insightsPeek = 16.dp
    val density = LocalDensity.current
    // Moved on the GPU rather than scrolled, so the movement stays smooth
    val insightsLift = remember { Animatable(0.dp, Dp.VectorConverter) }
    val liftSpec = tween<Dp>(durationMillis = 300, easing = FastOutSlowInEasing)

    // Back to the top of the page, the page no longer moved up
    fun scrollToFirstScreen() {
        scope.launch(ExceptionHandler()) { listState.animateScrollToItem(0) }
        scope.launch(ExceptionHandler()) { insightsLift.animateTo(0.dp, liftSpec) }
    }

    // The insights got focus: the page moves up a little, a hint that there is more below
    fun liftForInsights() {
        scope.launch(ExceptionHandler()) {
            val peekPx = with(density) { insightsPeek.roundToPx() }
            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > peekPx) {
                // Coming up from the consensus: scroll the whole way there, then swap the scroll
                // for the lift in one frame, so the page moves in one direction only
                listState.animateScrollToItem(0, peekPx)
                insightsLift.snapTo(insightsPeek)
                listState.scrollBy(-peekPx.toFloat())
            } else {
                insightsLift.animateTo(insightsPeek, liftSpec)
            }
        }
    }

    // Focus reached the consensus: the lift is swapped for the same scroll in one frame (nothing
    // moves), then the page scrolls on to the poster, so the page moves in one direction only
    fun scrollToConsensus() {
        scope.launch(ExceptionHandler()) {
            val lifted = insightsLift.value
            if (lifted > 0.dp) {
                insightsLift.snapTo(0.dp)
                listState.scrollBy(with(density) { lifted.toPx() })
            }
            listState.animateScrollToItem(1)
        }
    }
    var headerHeight by remember { mutableStateOf(0.dp) }
    // A long press on the play button while resuming: reset or mark as played
    var showResumeMenu by remember { mutableStateOf(false) }
    val resumeLongClick: (() -> Unit)? =
        if (resumePosition > Duration.ZERO) {
            { showResumeMenu = true }
        } else {
            null
        }
    val insightCards = rememberInsightCards(state.insights)
    var openInsight by remember { mutableStateOf<InsightCard?>(null) }
    // The full plot leads the dialog's cards, so left and right move between it and the insights
    val plotHeading = stringResource(R.string.insights_plot)
    val fullPlot = state.insights?.plotLong ?: dto.overview
    // The translated tagline from Media Insights when it has one, else Jellyfin's
    val tagline = state.insights?.tagline ?: dto.taglines?.firstOrNull()
    val dialogCards =
        remember(insightCards, fullPlot, plotHeading, tagline) {
            listOfNotNull(fullPlot?.let { InsightCard(plotHeading, it, it, lead = tagline) }) + insightCards
        }
    val (cast, crew) = remember(state.people) { state.people.splitCastAndCrew() }

    RequestOrRestoreFocus(focusRequesters.getOrNull(position))

    Box(modifier = modifier) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                // The rows' dark background reaches the bottom of the screen
                contentPadding = PaddingValues(bottom = 0.dp),
                // Full width, so the row panel reaches the screen's edges
                modifier =
                    Modifier
                        .fillMaxSize()
                        .bleedToScreenEdges()
                        .graphicsLayer { translationY = -insightsLift.value.toPx() },
            ) {
                item {
                    // Rows and buttons inside scroll sideways the usual way
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        // The first screen: logo, details, plot and play button at the top, the insights
                        // at the bottom. Nothing scrolls until focus reaches the consensus below
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = screenHeight)
                                    .onFocusChanged { firstScreenHasFocus = it.hasFocus },
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(0.dp),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .pageSidePadding(),
                            ) {
                                MovieDetailsHeader(
                                    preferences = preferences,
                                    movie = movie,
                                    chosenStreams = state.chosenStreams,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = HeaderUtils.topPadding, bottom = Spacing.sm)
                                            .onSizeChanged { headerHeight = with(density) { it.height.toDp() } },
                                )
                                // The plot, under the stream labels
                                // The short plot from Media Insights when it has one; the dialog shows the full one
                                (state.insights?.plotShort ?: dto.overview)?.let { overview ->
                                    MovieOverview(
                                        overview = overview,
                                        onClick = { openInsight = dialogCards.firstOrNull() },
                                        onFocusChanged = {
                                            if (it.isFocused) {
                                                position = HEADER_ROW
                                                scrollToFirstScreen()
                                            }
                                        },
                                        modifier =
                                            Modifier
                                                .padding(start = (HeaderUtils.startPadding - Spacing.sm).coerceAtLeast(0.dp))
                                                // As wide as the plot on the home screen's carousel
                                                .widthIn(max = FluidLayout.plotWidth()),
                                        // A tall logo leaves room for two lines only, so the insights
                                        // stay at the bottom of the first screen
                                        maxLines = if (headerHeight > headerMaxHeight) 2 else 3,
                                    )
                                }
                                Spacer(Modifier.height(Spacing.lg))
                                // As on the series page: once watched part way, the picture of the
                                // chapter it stopped in before the play button
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = HeaderUtils.startPadding),
                                ) {
                                    if (resumePosition > Duration.ZERO) {
                                        ResumeThumbnail(
                                            item = movie,
                                            resume = resumePosition,
                                            width = 124.dp,
                                            height = 70.dp,
                                            fallbackType =
                                                if (dto.imageTags?.containsKey(ImageType.THUMB) == true) {
                                                    ImageType.THUMB
                                                } else {
                                                    ImageType.BACKDROP
                                                },
                                        )
                                    }
                                    MoviePlayRow(
                                        resumePosition = resumePosition,
                                        runtime = dto.runTimeTicks?.ticks,
                                        playOnClick = {
                                            position = HEADER_ROW
                                            playOnClick.invoke(it)
                                        },
                                        onLongClick = resumeLongClick,
                                        onFocusChanged = {
                                            if (it.isFocused) {
                                                position = HEADER_ROW
                                                scrollToFirstScreen()
                                            }
                                        },
                                        startPadding = 0.dp,
                                        modifier = Modifier.focusRequester(focusRequesters[HEADER_ROW]),
                                    )
                                }
                            }
                            if (insightCards.isNotEmpty()) {
                                // Runs to the right edge of the screen, the first card level with the title
                                InsightsRow(
                                    cards = insightCards,
                                    onClick = { openInsight = it },
                                    onFocusChanged = {
                                        if (it.isFocused) {
                                            position = INSIGHTS_ROW
                                            liftForInsights()
                                        }
                                    },
                                    modifier =
                                        Modifier
                                            .pageStartPadding()
                                            // The row has sm padding inside for the focused card's scale
                                            .padding(top = Spacing.xl - Spacing.sm, bottom = Spacing.xl - Spacing.sm)
                                            .focusRequester(focusRequesters[INSIGHTS_ROW]),
                                )
                            }
                        }
                    }
                }
                // Everything from the consensus down, together on the row panel
                item {
                    // Rows and buttons inside scroll sideways the usual way
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        DetailRowsGroup {
                            // The poster and the full consensus, with all the buttons. Focus here scrolls the
                            // page and hides the backdrop image
                            MovieConsensusCard(
                                movie = movie,
                                insights = state.insights,
                                // Above the consensus
                                tagline = tagline,
                                buttons = {
                                    ExpandablePlayButtons(
                                        title = movie.title ?: "",
                                        resumePosition = resumePosition,
                                        watched = dto.userData?.played ?: false,
                                        favorite = dto.userData?.isFavorite ?: false,
                                        playOnClick = {
                                            position = OVERVIEW_ROW
                                            playOnClick.invoke(it)
                                        },
                                        moreOnClick = moreOnClick,
                                        watchOnClick = watchOnClick,
                                        favoriteOnClick = favoriteOnClick,
                                        buttonOnFocusChanged = {
                                            if (it.isFocused) {
                                                position = OVERVIEW_ROW
                                                // The top of the screen at the poster, with the row
                                                // panel's top padding as air above it
                                                scrollToConsensus()
                                            }
                                        },
                                        trailers = state.trailers,
                                        trailerOnClick = {
                                            position = TRAILER_ROW
                                            trailerOnClick.invoke(it)
                                        },
                                        canDelete = canDelete,
                                        onConfirmDelete = onConfirmDelete,
                                        chooseVersionParams =
                                            remember(state.chosenStreams, movie, onChooseVersion) {
                                                ChooseVersionParams(
                                                    chosenStreams = state.chosenStreams,
                                                    mediaSources = movie.data.mediaSources.orEmpty(),
                                                    onChooseVersion = onChooseVersion,
                                                )
                                            },
                                        // Room for the focused button to grow without being cut off at
                                        // the row's left edge, moved back so the button still lines up
                                        // with the text
                                        startPadding = Spacing.sm,
                                        playOnLongClick = resumeLongClick,
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .offset(x = -Spacing.sm),
                                    )
                                },
                                // The whole franchise (trilogy, film series) in release order, this
                                // movie included, beside the consensus
                                side =
                                    state.franchise?.movies?.let { movies ->
                                        @Composable {
                                            FranchiseCarousel(
                                                movies = movies,
                                                onClick = { index, item ->
                                                    position = FRANCHISE_ROW
                                                    if (item.id != movie.id) onClickItem.invoke(index, item)
                                                },
                                                onLongClick = { index, item ->
                                                    position = FRANCHISE_ROW
                                                    onLongClickItem.invoke(index, item)
                                                },
                                                onFocusChanged = {
                                                    if (it.hasFocus) {
                                                        position = FRANCHISE_ROW
                                                        scrollToConsensus()
                                                    }
                                                },
                                                modifier = Modifier.focusRequester(focusRequesters[FRANCHISE_ROW]),
                                            )
                                        }
                                    },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        // The poster lines up with the title
                                        .padding(start = HeaderUtils.startPadding, top = Spacing.lg, bottom = Spacing.lg)
                                        .onFocusChanged { consensusHasFocus = it.hasFocus }
                                        .focusRequester(focusRequesters[OVERVIEW_ROW]),
                            )
                            cast.letNotEmpty { people ->
                                PersonRow(
                                    people = people,
                                    title = R.string.cast_title,
                                    showAppearances = true,
                                    onClick = {
                                        position = PEOPLE_ROW
                                        onClickPerson.invoke(it)
                                    },
                                    onLongClick = { index, person ->
                                        position = PEOPLE_ROW
                                        onLongClickPerson.invoke(index, person)
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesters[PEOPLE_ROW]),
                                )
                            }
                            crew.letNotEmpty { people ->
                                PersonRow(
                                    people = people,
                                    title = R.string.behind_the_camera,
                                    showAppearances = true,
                                    onClick = {
                                        position = CREW_ROW
                                        onClickPerson.invoke(it)
                                    },
                                    onLongClick = { index, person ->
                                        position = CREW_ROW
                                        onLongClickPerson.invoke(index, person)
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesters[CREW_ROW]),
                                )
                            }
                            // The sections after the cast and crew, with more space between them
                            Column(
                                verticalArrangement = Arrangement.spacedBy(sectionSpacing),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = sectionSpacing - Spacing.md),
                            ) {
                                state.chapters.letNotEmpty { chapters ->
                                    ChapterRow(
                                        chapters = chapters,
                                        onClick = {
                                            position = CHAPTER_ROW
                                            playOnClick.invoke(it.position)
                                        },
                                        onLongClick = {},
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequesters[CHAPTER_ROW]),
                                    )
                                }
                                state.extras.letNotEmpty { extras ->
                                    ExtrasRow(
                                        extras = extras,
                                        onClickItem = { index, item ->
                                            position = EXTRAS_ROW
                                            onClickExtra.invoke(index, item)
                                        },
                                        onLongClickItem = { _, _ -> },
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequesters[EXTRAS_ROW]),
                                    )
                                }
                                // The director's other movies, after the extras
                                state.directorMovies.letNotEmpty { movies ->
                                    ItemRow(
                                        title = stringResource(R.string.more_from_director, state.directorName ?: ""),
                                        items = movies,
                                        onClickItem = { index, item ->
                                            position = DIRECTOR_ROW
                                            onClickItem.invoke(index, item)
                                        },
                                        onLongClickItem = { index, item ->
                                            position = DIRECTOR_ROW
                                            onLongClickItem.invoke(index, item)
                                        },
                                        cardContent = { index, item, mod, onClick, onLongClick ->
                                            SeasonCard(
                                                item = item,
                                                onClick = onClick,
                                                onLongClick = onLongClick,
                                                modifier = mod,
                                                showImageOverlay = true,
                                                imageHeight = Cards.height2x3,
                                                imageWidth = Dp.Unspecified,
                                            )
                                        },
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequesters[DIRECTOR_ROW]),
                                    )
                                }
                                // Movies with the first actor in the cast who has enough, under the director's
                                state.actorMovies?.let { actor ->
                                    actor.movies.letNotEmpty { movies ->
                                        ItemRow(
                                            title = stringResource(R.string.more_with_actor, actor.name),
                                            items = movies,
                                            onClickItem = { index, item ->
                                                position = ACTOR_ROW
                                                onClickItem.invoke(index, item)
                                            },
                                            onLongClickItem = { index, item ->
                                                position = ACTOR_ROW
                                                onLongClickItem.invoke(index, item)
                                            },
                                            cardContent = { index, item, mod, onClick, onLongClick ->
                                                SeasonCard(
                                                    item = item,
                                                    onClick = onClick,
                                                    onLongClick = onLongClick,
                                                    modifier = mod,
                                                    showImageOverlay = true,
                                                    imageHeight = Cards.height2x3,
                                                    imageWidth = Dp.Unspecified,
                                                )
                                            },
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(focusRequesters[ACTOR_ROW]),
                                        )
                                    }
                                }
                                // The collections it's in, below the cast and above similar titles
                                InCollectionsRow(movie.id, Modifier.fillMaxWidth())
                                state.similar.letNotEmpty { similar ->
                                    val imageHeight =
                                        remember(movie.type) {
                                            if (movie.type == BaseItemKind.MOVIE) {
                                                Cards.height2x3
                                            } else {
                                                Cards.heightEpisode
                                            }
                                        }
                                    ItemRow(
                                        title = stringResource(R.string.more_like_this),
                                        items = similar,
                                        onClickItem = { index, item ->
                                            position = SIMILAR_ROW
                                            onClickItem.invoke(index, item)
                                        },
                                        onLongClickItem = { index, similar ->
                                            position = SIMILAR_ROW
                                            onLongClickItem.invoke(index, similar)
                                        },
                                        cardContent = { index, item, mod, onClick, onLongClick ->
                                            SeasonCard(
                                                item = item,
                                                onClick = onClick,
                                                onLongClick = onLongClick,
                                                modifier = mod,
                                                showImageOverlay = true,
                                                imageHeight = imageHeight,
                                                imageWidth = Dp.Unspecified,
                                            )
                                        },
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequesters[SIMILAR_ROW]),
                                    )
                                }
                                state.discovered.letNotEmpty { discovered ->
                                    DiscoverRow(
                                        row =
                                            DiscoverRowData(
                                                ResStringProvider(R.string.discover),
                                                DataLoadingState.Success(discovered),
                                                type = DiscoverRequestType.UNKNOWN,
                                            ),
                                        onClickItem = { index: Int, item: DiscoverItem ->
                                            position = DISCOVER_ROW
                                            onClickDiscover.invoke(index, item)
                                        },
                                        onLongClickItem = { _, _ -> },
                                        onCardFocus = {},
                                        focusRequester = focusRequesters[DISCOVER_ROW],
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showResumeMenu) {
            DialogPopup(
                showDialog = true,
                title = movie.title ?: "",
                dialogItems =
                    listOf(
                        DialogItem(
                            headlineContent = { Text(stringResource(R.string.reset)) },
                            onClick = { setPlayed(false) },
                        ),
                        DialogItem(
                            headlineContent = { Text(stringResource(R.string.mark_watched)) },
                            onClick = { setPlayed(true) },
                        ),
                    ),
                onDismissRequest = { showResumeMenu = false },
                dismissOnClick = true,
                waitToLoad = true,
            )
        }
        openInsight?.let { card ->
            InsightDialog(
                cards = dialogCards,
                startIndex = dialogCards.indexOf(card),
                onDismissRequest = { openInsight = null },
            )
        }
    }
}
