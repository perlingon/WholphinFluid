package com.github.damontecres.wholphin.ui.detail.series

import android.content.res.Resources
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.ExtrasItem
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.MediaInsights
import com.github.damontecres.wholphin.data.model.Person
import com.github.damontecres.wholphin.data.model.SeriesRenewal
import com.github.damontecres.wholphin.data.model.Trailer
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.TrailerService
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.RequestOrRestoreFocus
import com.github.damontecres.wholphin.ui.cards.ExtrasRow
import com.github.damontecres.wholphin.ui.cards.ItemRow
import com.github.damontecres.wholphin.ui.cards.PersonRow
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.cards.splitCastAndCrew
import com.github.damontecres.wholphin.ui.components.Button
import com.github.damontecres.wholphin.ui.components.ConfirmDialog
import com.github.damontecres.wholphin.ui.components.ContextMenu
import com.github.damontecres.wholphin.ui.components.ContextMenuActions
import com.github.damontecres.wholphin.ui.components.ContextMenuDialog
import com.github.damontecres.wholphin.ui.components.DeleteButton
import com.github.damontecres.wholphin.ui.components.DetailRowsGroup
import com.github.damontecres.wholphin.ui.components.DialogItem
import com.github.damontecres.wholphin.ui.components.DialogParams
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.ExpandableFaButton
import com.github.damontecres.wholphin.ui.components.ExpandablePlayButton
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.InCollectionsRow
import com.github.damontecres.wholphin.ui.components.LoadingPage
import com.github.damontecres.wholphin.ui.components.Optional
import com.github.damontecres.wholphin.ui.components.OverviewText
import com.github.damontecres.wholphin.ui.components.PageStartPadding
import com.github.damontecres.wholphin.ui.components.PersonContextActions
import com.github.damontecres.wholphin.ui.components.QuickDetails
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.components.TrailerButton
import com.github.damontecres.wholphin.ui.components.bleedToScreenEdges
import com.github.damontecres.wholphin.ui.components.pageSidePadding
import com.github.damontecres.wholphin.ui.components.pageStartPadding
import com.github.damontecres.wholphin.ui.data.AddPlaylistViewModel
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialog
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialogInfo
import com.github.damontecres.wholphin.ui.detail.PlaylistDialog
import com.github.damontecres.wholphin.ui.detail.movie.FranchiseCarousel
import com.github.damontecres.wholphin.ui.detail.movie.InsightCard
import com.github.damontecres.wholphin.ui.detail.movie.InsightDialog
import com.github.damontecres.wholphin.ui.detail.movie.InsightsRow
import com.github.damontecres.wholphin.ui.detail.movie.rememberInsightCards
import com.github.damontecres.wholphin.ui.discover.DiscoverRow
import com.github.damontecres.wholphin.ui.discover.DiscoverRowData
import com.github.damontecres.wholphin.ui.dot
import com.github.damontecres.wholphin.ui.letNotEmpty
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.rememberInt
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.ui.util.ResStringProvider
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.DiscoverRequestType
import com.github.damontecres.wholphin.util.ExceptionHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.serializer.toUUID
import java.util.UUID
import kotlin.time.Duration

@Composable
fun SeriesDetails(
    preferences: UserPreferences,
    destination: Destination.MediaItem,
    modifier: Modifier = Modifier,
    // Opened for an episode or season: the page starts scrolled to it
    initialSeasonEpisode: SeasonEpisodeIds? = null,
    viewModel: SeriesViewModel =
        hiltViewModel<SeriesViewModel, SeriesViewModel.Factory>(
            creationCallback = {
                it.create(destination.itemId, initialSeasonEpisode, SeriesPageType.DETAILS)
            },
        ),
    playlistViewModel: AddPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current

    val state by viewModel.state.collectAsState()
    val playlistState by playlistViewModel.playlistState.collectAsState()

    var overviewDialog by remember { mutableStateOf<ItemDetailsDialogInfo?>(null) }
    var showContextMenu by remember { mutableStateOf<ContextMenu?>(null) }

    var showWatchConfirmation by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf<Optional<UUID>>(Optional.absent()) }

    val contextActions =
        remember {
            ContextMenuActions(
                navigateTo = viewModel::navigateTo,
                onClickWatch = { itemId, watched ->
                    if (itemId == destination.itemId) {
                        // Confirm if marking whole series
                        showWatchConfirmation = true
                    } else {
                        viewModel.setWatched(itemId, watched, null)
                    }
                },
                onClickFavorite = { itemId, favorite ->
                    viewModel.setFavorite(itemId, favorite, null)
                },
                onClickAddPlaylist = { itemId ->
                    playlistViewModel.loadPlaylists()
                    showPlaylistDialog = Optional.present(itemId)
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
                onClearChosenStreams = {},
            )
        }

    LifecycleResumeEffect(destination.itemId) {
        viewModel.refresh()

        onPauseOrDispose {
            viewModel.release()
        }
    }

    when (val st = state.series) {
        is DataLoadingState.Error -> {
            ErrorMessage(st, modifier)
        }

        DataLoadingState.Loading,
        DataLoadingState.Pending,
        -> {
            LoadingPage(modifier)
        }

        is DataLoadingState.Success<BaseItem> -> {
            LifecycleResumeEffect(destination.itemId) {
                viewModel.onResumePage()

                onPauseOrDispose {}
            }
            val series = st.data
            val played = series.data.userData?.played ?: false
            SeriesDetailsContent(
                preferences = preferences,
                series = series,
                allSeasons = state.seasons,
                episodes = state.episodes,
                trailers = state.trailers,
                extras = state.extras,
                people = state.people,
                similar = state.similar,
                insights = state.insights,
                nextUp = state.nextUp,
                caughtUpOnAiringSeason = state.caughtUpOnAiringSeason,
                upcomingEpisodes = state.upcoming,
                airingSeasonNumber = state.airingSeasonNumber,
                renewal = state.renewal,
                peopleInEpisode = state.peopleInEpisode,
                onEpisodeChosen = viewModel::lookupPeopleInEpisode,
                onShowSeason = { viewModel.showSeasonBackdrop(it.indexNumber) },
                restartEpisode = { viewModel.navigateTo(Destination.Playback(it.id, 0L)) },
                episodeFavoriteOnClick = { index, episode ->
                    viewModel.setFavorite(episode.id, !(episode.data.userData?.isFavorite ?: false), index)
                },
                initialSeasonEpisode = initialSeasonEpisode,
                miniseries = state.isMiniseries,
                played = played,
                favorite = series.data.userData?.isFavorite ?: false,
                canDelete = state.canDeleteSeries,
                modifier = modifier,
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
                onLongClickItem = { index, season ->
                    showContextMenu =
                        ContextMenu.ForBaseItem(
                            fromLongClick = true,
                            item = season,
                            chosenStreams = null,
                            showGoTo = true,
                            showStreamChoices = false,
                            canDelete = viewModel.canDelete(season, preferences.appPreferences),
                            canRemoveContinueWatching = false,
                            canRemoveNextUp = false,
                            actions = contextActions,
                        )
                },
                overviewOnClick = {
                    overviewDialog = ItemDetailsDialogInfo(series)
                },
                playOnClick = { shuffle ->
                    if (shuffle) {
                        viewModel.navigateTo(
                            Destination.PlaybackList(
                                itemId = series.id,
                                shuffle = true,
                            ),
                        )
                    } else {
                        viewModel.playNextUp()
                    }
                },
                playEpisode = { viewModel.navigateTo(Destination.Playback(it)) },
                episodeWatchOnClick = { index, episode ->
                    viewModel.setWatched(episode.id, !(episode.data.userData?.played ?: false), index)
                },
                onSelectSeason = { viewModel.loadEpisodes(it.id, it.indexNumber, showBackdrop = false) },
                onShowOverview = viewModel::showSeriesBackdrop,
                onShowTop = viewModel::showDefaultBackdrop,
                watchOnClick = { showWatchConfirmation = true },
                favoriteOnClick = {
                    val favorite = series.data.userData?.isFavorite ?: false
                    viewModel.setFavorite(series.id, !favorite, null)
                },
                trailerOnClick = {
                    TrailerService.onClick(context, it, viewModel::navigateTo)
                },
                onClickExtra = { _, extra ->
                    viewModel.navigateTo(extra.destination)
                },
                discoverSeries = state.discoverSeries,
                onClickDiscoverSeries = {
                    state.discoverSeries?.let {
                        viewModel.navigateTo(Destination.DiscoveredItem(it))
                    }
                },
                discovered = state.discovered,
                onClickDiscover = { index, item ->
                    viewModel.navigateTo(item.destination)
                },
                onShowContextMenu = {
                    showContextMenu = it
                },
                actions = contextActions,
            )
            if (showWatchConfirmation) {
                ConfirmDialog(
                    title = series.name ?: "",
                    body =
                        stringResource(if (played) R.string.mark_entire_series_as_unplayed else R.string.mark_entire_series_as_played),
                    onCancel = {
                        showWatchConfirmation = false
                    },
                    onConfirm = {
                        viewModel.setWatchedSeries(!played)
                        showWatchConfirmation = false
                    },
                )
            }
        }
    }
    showContextMenu?.let { contextMenu ->
        ContextMenuDialog(
            onDismissRequest = { showContextMenu = null },
            getMediaSource = viewModel.streamChoiceService::chooseSource,
            contextMenu = contextMenu,
            preferredSubtitleLanguage = null,
        )
    }
    overviewDialog?.let { info ->
        ItemDetailsDialog(
            info = info,
            showFilePath = false,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SeriesDetailsContent(
    preferences: UserPreferences,
    series: BaseItem,
    allSeasons: List<BaseItem?>,
    // The chosen season's episodes; with only one season, that season's
    episodes: EpisodeList,
    similar: List<BaseItem>,
    trailers: List<Trailer>,
    extras: List<ExtrasItem>,
    people: List<Person>,
    discovered: List<DiscoverItem>,
    insights: MediaInsights?,
    nextUp: BaseItem?,
    renewal: SeriesRenewal?,
    // The chosen episode's own cast and crew, once loaded
    peopleInEpisode: PeopleInItem,
    onEpisodeChosen: suspend (BaseItem) -> Unit,
    // The backdrop of the season chosen beside the episodes
    onShowSeason: (BaseItem) -> Unit,
    restartEpisode: (BaseItem) -> Unit,
    episodeFavoriteOnClick: (Int, BaseItem) -> Unit,
    initialSeasonEpisode: SeasonEpisodeIds?,
    miniseries: Boolean,
    played: Boolean,
    favorite: Boolean,
    canDelete: Boolean,
    // Every aired episode is watched, but the newest season is still on the air: nextUp is that
    // season's latest episode, and the season counts as being watched, not finished
    caughtUpOnAiringSeason: Boolean = false,
    // The season still on the air, by number, if any
    airingSeasonNumber: Int? = null,
    // The chosen season's episodes still to air, listed after the others
    upcomingEpisodes: UpcomingEpisodes? = null,
    onClickItem: (Int, BaseItem) -> Unit,
    onClickPerson: (Person) -> Unit,
    onLongClickItem: (Int, BaseItem) -> Unit,
    overviewOnClick: () -> Unit,
    playOnClick: (Boolean) -> Unit,
    playEpisode: (BaseItem) -> Unit,
    episodeWatchOnClick: (Int, BaseItem) -> Unit,
    onSelectSeason: (BaseItem) -> Unit,
    // The overview tab: the series' backdrop
    onShowOverview: () -> Unit,
    // Back at the top of the page: the backdrop of the season to continue in
    onShowTop: () -> Unit,
    watchOnClick: () -> Unit,
    favoriteOnClick: () -> Unit,
    trailerOnClick: (Trailer) -> Unit,
    onClickExtra: (Int, ExtrasItem) -> Unit,
    onShowContextMenu: (ContextMenu) -> Unit,
    actions: ContextMenuActions,
    onClickDiscover: (Int, DiscoverItem) -> Unit,
    discoverSeries: DiscoverItem?,
    onClickDiscoverSeries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    // Opened for an episode, focus starts in the episode row (the page opens there, with empty
    // cards until the episodes are loaded)
    var position by rememberInt(if (initialSeasonEpisode != null) SEASONS_ROW else HEADER_ROW)
    val focusRequesters = remember { List(SEASON_LIST_ROW + 1) { FocusRequester() } }
    RequestOrRestoreFocus(focusRequesters.getOrNull(position))
    // The first button changes once the next episode is known: the play button is swapped for
    // the episode to watch. The focused button then leaves the page and focus would end up in the
    // side menu, so right after opening, focus goes to the new button instead
    val openedAt = remember { System.currentTimeMillis() }
    LaunchedEffect(nextUp != null) {
        // Not when the page was opened for an episode: focus goes to that episode instead
        if (initialSeasonEpisode == null && position == HEADER_ROW && System.currentTimeMillis() - openedAt < 3_000) {
            withFrameNanos { }
            focusRequesters[HEADER_ROW].tryRequestFocus()
        }
    }

    // While focus is in the first screen or in the block right under it (tabs, episodes, text and
    // buttons) the page decides where it scrolls; further down the rows scroll the usual way
    // Opened for an episode, the page starts at the episodes, without scrolling there
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (initialSeasonEpisode != null) 1 else 0)
    var firstScreenHasFocus by remember { mutableStateOf(false) }
    var topBlockHasFocus by remember { mutableStateOf(false) }
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val bringIntoViewSpec =
        remember(defaultBringIntoViewSpec) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float =
                    if (firstScreenHasFocus || topBlockHasFocus) {
                        0f
                    } else {
                        defaultBringIntoViewSpec.calculateScrollDistance(offset, size, containerSize)
                    }
            }
        }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp

    fun scrollToFirstScreen() {
        scope.launch(ExceptionHandler()) { listState.animateScrollToItem(0) }
    }

    fun scrollToTopBlock() {
        scope.launch(ExceptionHandler()) { listState.animateScrollToItem(1) }
    }

    val insightCards = rememberInsightCards(insights)
    var openInsight by remember { mutableStateOf<InsightCard?>(null) }
    val plotHeading = stringResource(R.string.insights_plot)
    val fullPlot = insights?.plotLong ?: series.data.overview
    val tagline = insights?.tagline ?: series.data.taglines?.firstOrNull()
    val dialogCards =
        remember(insightCards, fullPlot, plotHeading, tagline) {
            listOfNotNull(fullPlot?.let { InsightCard(plotHeading, it, it, lead = tagline) }) + insightCards
        }

    // Some of the series is watched, so the play buttons read "Continue"
    val started =
        caughtUpOnAiringSeason ||
            (nextUp?.resumeMs ?: 0L) > 0L ||
            series.data.userData?.let {
                !it.played && ((it.playedPercentage ?: 0.0) > 0.0 || (it.playbackPositionTicks ?: 0L) > 0L)
            } == true ||
            (nextUp?.data?.indexNumber ?: 1) > 1 ||
            (nextUp?.data?.parentIndexNumber ?: 1) > 1

    // What is known about the next season, only once the series has been begun (or finished):
    // before that it is not what the person is looking for
    val shownRenewal = renewal?.takeIf { started || played }
    // The season of the episode to start or continue with
    val nextUpSeason =
        nextUp?.let { episode ->
            allSeasons.firstOrNull {
                it?.id == episode.data.seasonId ||
                    (it?.indexNumber != null && it.indexNumber == episode.data.parentIndexNumber)
            }
        }

    val episodeList = (episodes as? EpisodeList.Success)
    // A miniseries has one tab for its episodes ("6 episodes"), its specials left out
    val seasons =
        remember(allSeasons, miniseries) {
            if (miniseries) {
                listOfNotNull(allSeasons.firstOrNull { (it?.indexNumber ?: 0) > 0 } ?: allSeasons.firstOrNull())
            } else {
                allSeasons
            }
        }
    // The tabs: the episodes first, then the overview
    var mainTab by rememberSaveable { mutableIntStateOf(EPISODES_TAB) }
    // The season chosen beside the episodes (an index into the seasons), -1 until known
    var selectedSeason by rememberSaveable { mutableIntStateOf(-1) }
    // Chosen by the person, or by the episode the page was opened for: no longer follows next up
    var seasonChosen by rememberSaveable { mutableStateOf(false) }
    var focusEpisodesWhenLoaded by remember { mutableStateOf(false) }
    // Focus waits here while right from the last episode switches to the next season's row
    val seasonSwitchHolder = remember { FocusRequester() }
    var holdForSeasonSwitch by remember { mutableStateOf(false) }
    // Moved on to this season by going right from the last episode of the one before: it starts
    // at its first episode, not at the episode to watch next
    var startAtFirstEpisodeOf by remember { mutableStateOf<UUID?>(null) }
    // Opened for an episode or season: its season beside the episodes, with the episode in focus
    var openedForEpisode by rememberSaveable { mutableStateOf(false) }
    // Runs again as the seasons arrive: they are often not loaded yet when the page opens
    LaunchedEffect(initialSeasonEpisode, seasons) {
        val target = initialSeasonEpisode ?: return@LaunchedEffect
        if (openedForEpisode || seasons.isEmpty()) return@LaunchedEffect
        val index =
            seasons
                .indexOfFirst { it?.id == target.seasonId }
                .takeIf { it >= 0 }
                ?: seasons.indexOfFirst { it?.indexNumber != null && it.indexNumber == target.seasonNumber }
        // Not among the seasons loaded so far: wait for the rest
        if (index < 0 && seasons.any { it == null }) return@LaunchedEffect
        if (index >= 0) selectedSeason = index
        mainTab = EPISODES_TAB
        seasonChosen = true
        openedForEpisode = true
        focusEpisodesWhenLoaded = true
    }
    // Otherwise the season to continue in, else the first that isn't the specials
    LaunchedEffect(seasons, nextUp?.id) {
        if (seasonChosen || initialSeasonEpisode != null || seasons.isEmpty()) return@LaunchedEffect
        val continueIndex =
            nextUp?.let { episode ->
                seasons.indexOfFirst {
                    it?.id == episode.data.seasonId ||
                        (it?.indexNumber != null && it.indexNumber == episode.data.parentIndexNumber)
                }
            } ?: -1
        selectedSeason = continueIndex.takeIf { it >= 0 }
            ?: seasons.indexOfFirst { (it?.indexNumber ?: 0) > 0 }.takeIf { it >= 0 }
            ?: 0
    }
    val selectedSeasonItem = seasons.getOrNull(selectedSeason)
    // The chosen season's episodes still to air
    val upcoming =
        upcomingEpisodes
            ?.takeIf { it.seasonId == selectedSeasonItem?.id }
            ?.episodes
            .orEmpty()
    // "12 episodes" for the chosen season, or "3 of 6 episodes" while some are still to air
    val episodeCountText =
        (
            episodeList?.takeIf { it.seasonId == selectedSeasonItem?.id }?.episodes?.size
                ?: selectedSeasonItem?.data?.childCount
        )?.let { aired ->
            if (upcoming.isEmpty()) {
                resources.getQuantityString(R.plurals.episode_count, aired, aired)
            } else {
                val total = aired + upcoming.size
                resources.getQuantityString(R.plurals.episode_count_of, total, aired, total)
            }
        }
    // Seasons listed beside the episodes only with more than one; otherwise the episodes tab says
    // how many there are ("13 episodes")
    val showSeasonList = seasons.size > 1 && !miniseries
    val tabLabels =
        listOf(
            (if (showSeasonList) null else episodeCountText) ?: stringResource(R.string.series_episodes_tab),
            stringResource(R.string.series_overview_tab),
        )
    // Down at the tabs: the chosen season's backdrop beside the episodes, the series' on the overview
    LaunchedEffect(topBlockHasFocus, mainTab, selectedSeasonItem?.id) {
        if (!topBlockHasFocus) return@LaunchedEffect
        delay(200)
        if (mainTab == EPISODES_TAB && selectedSeasonItem != null) {
            onShowSeason(selectedSeasonItem)
        } else {
            onShowOverview()
        }
    }
    // The chosen season's episodes. Waits a moment, so moving quickly through the seasons doesn't
    // load every one
    LaunchedEffect(selectedSeasonItem?.id) {
        val season = selectedSeasonItem ?: return@LaunchedEffect
        if (episodeList?.seasonId != season.id) delay(200)
        onSelectSeason(season)
    }
    // The chosen season's episodes once loaded
    val loadedEpisodes = episodeList?.takeIf { it.seasonId == selectedSeasonItem?.id }
    // Until then empty cards, as many as the season has, so the row is there at once: it keeps
    // the page's height and focus has somewhere to go. The episodes fill in when they arrive
    val seasonEpisodes: List<BaseItem?> =
        loadedEpisodes?.episodes
            ?: List((selectedSeasonItem?.data?.childCount ?: 1).coerceAtLeast(1)) { null }
    // The row: the season's episodes, then once they are loaded the ones still to air, from
    // index [airedCount] on
    val airedCount = seasonEpisodes.size
    val rowEpisodes: List<BaseItem?> =
        if (loadedEpisodes != null && upcoming.isNotEmpty()) {
            // A view, not a copy: the loaded episodes keep filling in as their pages arrive
            remember(System.identityHashCode(loadedEpisodes.episodes), upcoming) {
                FollowedBy(loadedEpisodes.episodes, upcoming)
            }
        } else {
            seasonEpisodes
        }
    // The episode to start at, before the episodes are loaded: the one the page was opened for,
    // or the one to watch next, by its number
    val guessedEpisode =
        when {
            startAtFirstEpisodeOf != null && startAtFirstEpisodeOf == selectedSeasonItem?.id -> {
                1
            }

            initialSeasonEpisode != null && initialSeasonEpisode.seasonId == selectedSeasonItem?.id -> {
                initialSeasonEpisode.episodeNumber
            }

            nextUp != null && nextUp.data.seasonId == selectedSeasonItem?.id -> {
                nextUp.data.indexNumber
            }

            else -> {
                null
            }
        }?.minus(1)?.coerceAtLeast(0) ?: 0
    var focusedEpisode by remember(selectedSeasonItem?.id) { mutableIntStateOf(guessedEpisode) }
    // An episode of this season has had focus: the episode to start at is settled then
    var focusedInSeason by remember(selectedSeasonItem?.id) { mutableStateOf(false) }
    // An episode has had focus in the row, so the cast and crew follow the episode
    var episodeFocused by remember { mutableStateOf(false) }
    // The episode card that last had focus, and a way to put focus on the current one
    var lastFocusedEpisode by remember { mutableIntStateOf(-1) }
    val currentEpisodeRequester = remember { FocusRequester() }
    // The tallest the episode's plot and buttons have been
    var episodeBlockHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    // Height of the first screen's top part (logo down to the episode block), for placing the insights
    var firstScreenTopHeight by remember { mutableStateOf(0.dp) }
    // The tabs' own focus targets: Episodes, then Overview
    val tabRequesters = remember { List(2) { FocusRequester() } }
    // Back on the first screen of a show being watched: the season and episode to continue with
    // become the current ones again, so going down to the episodes always lands there
    val backToContinue = {
        val episode = nextUp?.takeIf { started }
        val seasonIndex =
            episode?.let {
                seasons.indexOfFirst { season ->
                    season?.id == it.data.seasonId ||
                        (season?.indexNumber != null && season.indexNumber == it.data.parentIndexNumber)
                }
            } ?: -1
        if (episode != null && seasonIndex >= 0) {
            mainTab = EPISODES_TAB
            selectedSeason = seasonIndex
            startAtFirstEpisodeOf = null
            // Same season as before: its episode is set here (another season starts there itself)
            if (seasons.getOrNull(seasonIndex)?.id == selectedSeasonItem?.id) {
                val byNumber = ((episode.data.indexNumber ?: 1) - 1).coerceAtLeast(0)
                focusedEpisode =
                    loadedEpisodes
                        ?.episodes
                        ?.let { list ->
                            byNumber.takeIf { list.getOrNull(it)?.id == episode.id }
                                ?: list.indexOfFirst { it?.id == episode.id }.takeIf { it >= 0 }
                        } ?: byNumber
                focusedInSeason = false
            }
        }
    }
    // Once loaded, the episode to start at is known for sure, unless an episode has focus already
    LaunchedEffect(loadedEpisodes?.seasonId) {
        val loaded = loadedEpisodes ?: return@LaunchedEffect
        if (!focusedInSeason) {
            focusedEpisode = if (startAtFirstEpisodeOf == loaded.seasonId) 0 else loaded.initialEpisodeIndex
        }
    }
    // The chosen episode's cast and crew while an episode is chosen, else the series'
    val chosenEpisode =
        loadedEpisodes
            ?.episodes
            ?.getOrNull(focusedEpisode)
            ?.takeIf { mainTab == EPISODES_TAB && episodeFocused }
    val episodePeople =
        peopleInEpisode
            .takeIf { chosenEpisode != null && it.itemId == chosenEpisode.id && it.people.isNotEmpty() }
            ?.people
    val shownPeople = episodePeople ?: people
    val (cast, crew) = remember(shownPeople) { shownPeople.splitCastAndCrew() }
    LaunchedEffect(chosenEpisode?.id) {
        // Only once focus has stayed on the episode a moment
        delay(300)
        chosenEpisode?.let { onEpisodeChosen(it) }
    }
    // A season or episode was chosen elsewhere: focus moves to its episodes. The row is there at
    // once (with empty cards until the episodes are loaded), so this need not wait for them
    var placeEpisodeFocus by remember { mutableStateOf(false) }
    var episodeRowHasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(selectedSeasonItem?.id, focusEpisodesWhenLoaded, mainTab) {
        if (focusEpisodesWhenLoaded && mainTab == EPISODES_TAB && selectedSeasonItem != null) {
            focusEpisodesWhenLoaded = false
            // Set first, so nothing else sends focus back to the top while this runs
            position = SEASONS_ROW
            // The episodes are below the first screen, so not laid out yet: scroll there first
            listState.scrollToItem(1)
            // A card focused before, in another place, does not count
            if (!episodeRowHasFocus) lastFocusedEpisode = -1
            placeEpisodeFocus = true
        }
    }
    // Keeps putting focus on the current episode's card until that card has it and the episodes
    // are loaded: the current episode can still change when they arrive (for up to 5 seconds)
    LaunchedEffect(placeEpisodeFocus, focusedEpisode, loadedEpisodes != null) {
        if (!placeEpisodeFocus) return@LaunchedEffect
        val started = System.currentTimeMillis()
        while (System.currentTimeMillis() - started < 5_000) {
            withFrameNanos { }
            if (lastFocusedEpisode == focusedEpisode) {
                if (loadedEpisodes != null) placeEpisodeFocus = false
                // Done for now; runs again if the current episode changes
                return@LaunchedEffect
            }
            currentEpisodeRequester.tryRequestFocus()
            delay(50)
        }
        placeEpisodeFocus = false
    }

    // The play button and the other buttons, under the consensus or an episode's plot
    @Composable
    fun ButtonRow(
        playLabel: String,
        onPlay: () -> Unit,
        rowPosition: Int,
        episode: Pair<Int, BaseItem>?,
    ) {
        val onFocus: (FocusState) -> Unit = {
            if (it.isFocused) {
                position = rowPosition
                scrollToTopBlock()
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.offset(x = -Spacing.sm).padding(start = Spacing.sm, top = Spacing.sm, bottom = Spacing.sm),
        ) {
            Button(
                onClick = onPlay,
                contentPadding =
                    PaddingValues(start = Spacing.xs, end = Spacing.md, top = Spacing.xs, bottom = Spacing.xs),
                modifier = Modifier.onFocusChanged(onFocus),
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(text = playLabel, style = MaterialTheme.typography.titleSmall)
            }
            if (episode != null) {
                val (index, item) = episode
                val episodePlayed = item.data.userData?.played ?: false
                val episodeFavorite = item.data.userData?.isFavorite ?: false
                if (item.resumeMs > 0L) {
                    ExpandableFaButton(
                        title = R.string.restart,
                        iconStringRes = R.string.fa_rotate_left,
                        onClick = { restartEpisode(item) },
                        modifier = Modifier.onFocusChanged(onFocus),
                    )
                }
                ExpandableFaButton(
                    title = if (episodePlayed) R.string.mark_unwatched else R.string.mark_watched,
                    iconStringRes = if (episodePlayed) R.string.fa_eye else R.string.fa_eye_slash,
                    onClick = { episodeWatchOnClick(index, item) },
                    modifier = Modifier.onFocusChanged(onFocus),
                )
                ExpandableFaButton(
                    title = if (episodeFavorite) R.string.remove_favorite else R.string.add_favorite,
                    iconStringRes = R.string.fa_heart,
                    onClick = { episodeFavoriteOnClick(index, item) },
                    iconColor = if (episodeFavorite) Color.Red else Color.Unspecified,
                    modifier = Modifier.onFocusChanged(onFocus),
                )
                ExpandableFaButton(
                    title = R.string.more,
                    iconStringRes = R.string.fa_ellipsis,
                    onClick = { onLongClickItem(index, item) },
                    modifier = Modifier.onFocusChanged(onFocus),
                )
            } else {
                ExpandableFaButton(
                    title = if (played) R.string.mark_unwatched else R.string.mark_watched,
                    iconStringRes = if (played) R.string.fa_eye else R.string.fa_eye_slash,
                    onClick = watchOnClick,
                    modifier = Modifier.onFocusChanged(onFocus),
                )
                ExpandableFaButton(
                    title = if (favorite) R.string.remove_favorite else R.string.add_favorite,
                    iconStringRes = R.string.fa_heart,
                    onClick = favoriteOnClick,
                    iconColor = if (favorite) Color.Red else Color.Unspecified,
                    modifier = Modifier.onFocusChanged(onFocus),
                )
                TrailerButton(
                    trailers = trailers,
                    trailerOnClick = trailerOnClick,
                    modifier = Modifier.onFocusChanged(onFocus),
                )
                if (canDelete) {
                    DeleteButton(
                        title = series.title ?: "",
                        onConfirmDelete = {
                            position = HEADER_ROW
                            actions.onDeleteItem.invoke(series)
                        },
                        modifier = Modifier.onFocusChanged(onFocus),
                    )
                }
                if (discoverSeries != null) {
                    ExpandableFaButton(
                        title = R.string.discover,
                        iconStringRes = R.string.fa_magnifying_glass_plus,
                        onClick = onClickDiscoverSeries,
                        modifier = Modifier.onFocusChanged(onFocus),
                    )
                }
            }
        }
    }

    val nextUpPlayLabel =
        nextUp?.data?.indexNumber?.let { stringResource(R.string.play_episode_n, it) }
            ?: stringResource(if (started) R.string.resume else R.string.play)

    // Where the panel below the first screen starts: a little left of the title
    val panelStart = (HeaderUtils.startPadding - Spacing.md).coerceAtLeast(0.dp)
    // From the episodes' left edge to the focused episode, so a bit of the one before it shows
    val episodePeek = 66.dp
    // Where the focused episode sits: after a glimpse of the one before it, or level with the
    // title without the season list
    val rowStart = if (showSeasonList) episodePeek else (HeaderUtils.startPadding - panelStart)
    // The episode's cast and crew line up with its plot and buttons
    val episodePeopleIndent =
        (panelStart + (if (showSeasonList) SeasonListWidth else 0.dp) + rowStart - HeaderUtils.startPadding)
            .coerceAtLeast(0.dp)

    Box(modifier = modifier) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            LazyColumn(
                state = listState,
                // The rows' dark background reaches the bottom of the screen
                contentPadding = PaddingValues(bottom = 0.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                // Full width, so the row panel reaches the screen's edges
                modifier = Modifier.fillMaxSize().bleedToScreenEdges(),
            ) {
                item {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        // The first screen: logo, details, plot and the episode to watch at the
                        // top; the insights at a fixed height from the top of the screen, whatever
                        // the episode block above them looks like (lower only if that block is
                        // taller than usual)
                        Column(
                            verticalArrangement = Arrangement.Top,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = screenHeight)
                                    .onFocusChanged {
                                        // Back up from the seasons and episodes: the page's own backdrop again
                                        if (it.hasFocus && !firstScreenHasFocus) {
                                            onShowTop()
                                            backToContinue()
                                        }
                                        firstScreenHasFocus = it.hasFocus
                                    },
                        ) {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .pageSidePadding()
                                        .onSizeChanged { firstScreenTopHeight = with(density) { it.height.toDp() } },
                            ) {
                                SeriesDetailsHeader(
                                    series = series,
                                    // With an episode to continue with: its season's own description,
                                    // when the season has one
                                    overview =
                                        nextUpSeason
                                            ?.takeIf { started }
                                            ?.data
                                            ?.overview
                                            ?.takeIf { it.isNotBlank() }
                                            ?: insights?.plotShort
                                            ?: series.data.overview,
                                    renewal = shownRenewal,
                                    // Numbered seasons, specials left out; the server's count
                                    // until every season is loaded
                                    seasonCount =
                                        if (allSeasons.isNotEmpty() && allSeasons.none { it == null }) {
                                            allSeasons.count { (it?.indexNumber ?: 0) > 0 }.takeIf { it > 0 }
                                                ?: allSeasons.size
                                        } else {
                                            series.data.childCount
                                        },
                                    showLogo = preferences.appPreferences.interfacePreferences.showLogos,
                                    overviewOnClick = { dialogCards.firstOrNull()?.let { openInsight = it } ?: overviewOnClick() },
                                    onFocusChanged = {
                                        if (it.isFocused) {
                                            position = HEADER_ROW
                                            scrollToFirstScreen()
                                        }
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = HeaderUtils.detailTopPadding, bottom = Spacing.lg),
                                )
                                if (nextUp != null) {
                                    SeriesContinueBlock(
                                        episode = nextUp,
                                        started = started,
                                        caughtUp = caughtUpOnAiringSeason,
                                        miniseries = miniseries,
                                        // A season still on the air: "Episode 5", not "of 5"
                                        episodesInSeason =
                                            nextUpSeason
                                                ?.takeIf { airingSeasonNumber == null || it.indexNumber != airingSeasonNumber }
                                                ?.data
                                                ?.childCount,
                                        onPlay = {
                                            position = HEADER_ROW
                                            playOnClick.invoke(false)
                                        },
                                        onFocusChanged = {
                                            if (it.isFocused) {
                                                position = HEADER_ROW
                                                scrollToFirstScreen()
                                            }
                                        },
                                        playModifier = Modifier.focusRequester(focusRequesters[HEADER_ROW]),
                                    )
                                } else {
                                    ExpandablePlayButton(
                                        title = if (started) R.string.resume else R.string.play,
                                        resume = Duration.ZERO,
                                        icon = Icons.Default.PlayArrow,
                                        onClick = {
                                            position = HEADER_ROW
                                            playOnClick.invoke(false)
                                        },
                                        modifier =
                                            Modifier
                                                .padding(start = HeaderUtils.startPadding)
                                                .focusRequester(focusRequesters[HEADER_ROW]),
                                    )
                                }
                            }
                            if (insightCards.isNotEmpty()) {
                                // The insight headings start this far from the top of the screen,
                                // as in the design (the row adds 8 dp of its own above the cards)
                                val insightsTop = 400.dp
                                Spacer(
                                    Modifier.height(
                                        (insightsTop - Spacing.sm - firstScreenTopHeight).coerceAtLeast(Spacing.md),
                                    ),
                                )
                                InsightsRow(
                                    cards = insightCards,
                                    onClick = { openInsight = it },
                                    onFocusChanged = {
                                        if (it.isFocused) {
                                            position = INSIGHTS_ROW
                                            scrollToFirstScreen()
                                        }
                                    },
                                    modifier =
                                        Modifier
                                            .pageStartPadding()
                                            .padding(bottom = Spacing.md)
                                            .focusRequester(focusRequesters[INSIGHTS_ROW]),
                                )
                            }
                        }
                    }
                }
                // Everything below the first screen, together on the row panel
                item {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        // At least a screen tall, so the panel's top can always reach the top of the
                        // screen, also while rows below it come and go
                        DetailRowsGroup(modifier = Modifier.heightIn(min = screenHeight)) {
                            // Tabs, episodes, the text and the buttons: focus here puts this block
                            // at the top of the screen
                            Column(
                                // A small gap under the tabs
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        // Room above the cast below
                                        .padding(bottom = Spacing.lg + Spacing.xs)
                                        .onFocusChanged { topBlockHasFocus = it.hasFocus },
                            ) {
                                SeriesSectionTabs(
                                    series = series,
                                    showLogo = preferences.appPreferences.interfacePreferences.showLogos,
                                    labels = tabLabels,
                                    selected = mainTab,
                                    onSelect = { mainTab = it },
                                    down = focusRequesters[SEASONS_ROW].takeIf { mainTab == EPISODES_TAB },
                                    tabRequesters = tabRequesters,
                                    enterFromAbove = EPISODES_TAB,
                                    onFocusChanged = {
                                        if (it.hasFocus) {
                                            position = TABS_ROW
                                            scrollToTopBlock()
                                        }
                                    },
                                    modifier =
                                        Modifier
                                            .padding(start = panelStart)
                                            .focusRequester(focusRequesters[TABS_ROW]),
                                )
                                if (mainTab == OVERVIEW_TAB) {
                                    // As on a movie page: the consensus and the buttons, with the
                                    // seasons' posters beside them where the franchise goes
                                    val withSeasons = seasons.size > 1
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(start = panelStart),
                                    ) {
                                        SeriesTextBlock(
                                            heading = insights?.consensus?.let { consensusHeading(insights) },
                                            text = insights?.consensus ?: series.data.overview,
                                            buttons = {
                                                ButtonRow(nextUpPlayLabel, { playOnClick(false) }, OVERVIEW_ROW, null)
                                            },
                                            // What is known about the next season, also under the consensus
                                            below =
                                                shownRenewal?.let {
                                                    @Composable {
                                                        SeriesRenewalLine(
                                                            renewal = it,
                                                            modifier = Modifier.padding(top = Spacing.sm),
                                                        )
                                                    }
                                                },
                                            modifier =
                                                Modifier
                                                    // Shares the room with the posters as on a movie page
                                                    .weight(if (withSeasons) 1.4f else 1f, fill = withSeasons)
                                                    .padding(start = HeaderUtils.startPadding - panelStart)
                                                    .focusRequester(focusRequesters[OVERVIEW_ROW]),
                                        )
                                        // Only with more than one season: one would just repeat the page
                                        if (withSeasons) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                FranchiseCarousel(
                                                    movies = seasons,
                                                    title = stringResource(R.string.tv_seasons),
                                                    onClick = { index, _ ->
                                                        // Over to this season's episodes, in focus
                                                        mainTab = EPISODES_TAB
                                                        selectedSeason = index
                                                        seasonChosen = true
                                                        startAtFirstEpisodeOf = null
                                                        focusEpisodesWhenLoaded = true
                                                    },
                                                    onLongClick = { index, season ->
                                                        position = SEASONS_ROW
                                                        onLongClickItem(index, season)
                                                    },
                                                    onFocusChanged = {
                                                        if (it.hasFocus) {
                                                            position = SEASONS_ROW
                                                            scrollToTopBlock()
                                                        }
                                                    },
                                                    modifier = Modifier.focusRequester(focusRequesters[SEASONS_ROW]),
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    // The seasons on the left, the chosen season's episodes beside
                                    // them, and the focused episode's plot and buttons under those
                                    Row(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(start = panelStart),
                                    ) {
                                        if (showSeasonList) {
                                            val seasonLabel = stringResource(R.string.tv_season)
                                            SeasonList(
                                                labels = seasons.map { it?.name ?: seasonLabel },
                                                selected = selectedSeason,
                                                selectedDetail = episodeCountText,
                                                onSelect = {
                                                    if (it != selectedSeason) startAtFirstEpisodeOf = null
                                                    selectedSeason = it
                                                    seasonChosen = true
                                                },
                                                onFocusChanged = {
                                                    if (it.hasFocus) {
                                                        position = SEASON_LIST_ROW
                                                        scrollToTopBlock()
                                                    }
                                                },
                                                toEpisodes = focusRequesters[SEASONS_ROW],
                                                // The season of the episode to watch next, once started
                                                watching =
                                                    if (started) {
                                                        nextUp?.let { episode ->
                                                            seasons.indexOfFirst {
                                                                it?.id == episode.data.seasonId ||
                                                                    (
                                                                        it?.indexNumber != null &&
                                                                            it.indexNumber == episode.data.parentIndexNumber
                                                                    )
                                                            }
                                                        } ?: -1
                                                    } else {
                                                        -1
                                                    },
                                                // Down from the last season: the first row after the cast
                                                belowLast =
                                                    when {
                                                        crew.isNotEmpty() -> focusRequesters[CREW_ROW]
                                                        extras.isNotEmpty() -> focusRequesters[EXTRAS_ROW]
                                                        similar.isNotEmpty() -> focusRequesters[SIMILAR_ROW]
                                                        discovered.isNotEmpty() -> focusRequesters[DISCOVER_ROW]
                                                        cast.isNotEmpty() -> focusRequesters[PEOPLE_ROW]
                                                        else -> null
                                                    },
                                                modifier =
                                                    Modifier
                                                        // As in the design: just below the top of the large episode
                                                        .padding(top = Spacing.md)
                                                        .focusRequester(focusRequesters[SEASON_LIST_ROW]),
                                            )
                                        }
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            // A new row for each season, so it starts at that
                                            // season's episode, not where the last one was left
                                            // Before the seasons are known, the season the page was opened for, so the row is not
                                            // made again (losing focus) when they arrive
                                            // Holds focus while the row is made again for the next season, so
                                            // focus doesn't leave the page (opening the side menu) on the way
                                            Box {
                                                Box(
                                                    modifier =
                                                        Modifier
                                                            .size(0.dp)
                                                            .focusRequester(seasonSwitchHolder)
                                                            .focusProperties { canFocus = holdForSeasonSwitch }
                                                            .onFocusChanged { if (!it.isFocused) holdForSeasonSwitch = false }
                                                            .focusable(),
                                                )
                                                key(selectedSeasonItem?.id ?: initialSeasonEpisode?.seasonId) {
                                                    SeriesEpisodeRow(
                                                        episodes = rowEpisodes,
                                                        upcomingFrom = airedCount,
                                                        growOnFocus = true,
                                                        currentIndex = focusedEpisode,
                                                        startPadding = rowStart,
                                                        leftOfFirst = focusRequesters[SEASON_LIST_ROW].takeIf { showSeasonList },
                                                        // Without the season list the row's fade starts at the screen's edge
                                                        bleedStart = if (showSeasonList) 0.dp else PageStartPadding + panelStart,
                                                        currentRequester = currentEpisodeRequester,
                                                        // Up goes to the Episodes tab, not the nearest one
                                                        up = tabRequesters[EPISODES_TAB],
                                                        // An episode still to air can't be played
                                                        onClick = { index, item ->
                                                            position = SEASONS_ROW
                                                            if (index < airedCount) playEpisode(item)
                                                        },
                                                        onLongClick = { index, item ->
                                                            position = SEASONS_ROW
                                                            if (index < airedCount) onLongClickItem(index, item)
                                                        },
                                                        // No focus frame until focus sits on the current episode
                                                        showFocus = !placeEpisodeFocus,
                                                        // Right from the last episode: the next season's first
                                                        // episode; from the last season's, the season list
                                                        rightOfLast =
                                                            if (showSeasonList) {
                                                                {
                                                                    val next = selectedSeason + 1
                                                                    val nextSeason = seasons.getOrNull(next)
                                                                    if (nextSeason != null) {
                                                                        holdForSeasonSwitch = true
                                                                        seasonSwitchHolder.tryRequestFocus()
                                                                        startAtFirstEpisodeOf = nextSeason.id
                                                                        // The card left behind is gone with its row: whichever
                                                                        // card it was, focus still has to be placed
                                                                        lastFocusedEpisode = -1
                                                                        episodeRowHasFocus = false
                                                                        selectedSeason = next
                                                                        seasonChosen = true
                                                                        focusEpisodesWhenLoaded = true
                                                                    } else if (next > seasons.lastIndex) {
                                                                        focusRequesters[SEASON_LIST_ROW].tryRequestFocus()
                                                                    }
                                                                }
                                                            } else {
                                                                null
                                                            },
                                                        // While focus is still being placed, a card that takes it on
                                                        // the way (such as the first) does not change the current episode
                                                        onFocusEpisode = {
                                                            if (!placeEpisodeFocus) {
                                                                focusedEpisode = it
                                                                focusedInSeason = true
                                                            }
                                                            lastFocusedEpisode = it
                                                            episodeFocused = true
                                                            position = SEASONS_ROW
                                                            scrollToTopBlock()
                                                        },
                                                        modifier =
                                                            Modifier
                                                                .focusRequester(focusRequesters[SEASONS_ROW])
                                                                .onFocusChanged { episodeRowHasFocus = it.hasFocus },
                                                    )
                                                }
                                            }
                                            // The plot and buttons keep the tallest height they have had, so the
                                            // page does not jump while the next season's episodes load
                                            Box(modifier = Modifier.heightIn(min = episodeBlockHeight)) {
                                                val upcomingEpisode =
                                                    rowEpisodes.getOrNull(focusedEpisode)?.takeIf { focusedEpisode >= airedCount }
                                                if (upcomingEpisode != null) {
                                                    // Still to air: when, and no buttons
                                                    SeriesTextBlock(
                                                        heading = null,
                                                        text = upcomingAirText(upcomingEpisode, long = true),
                                                        textMaxWidth = 457.dp,
                                                        maxLines = 3,
                                                        buttons = {},
                                                        modifier = Modifier.padding(start = rowStart),
                                                    )
                                                }
                                                seasonEpisodes.getOrNull(focusedEpisode)?.let { episode ->
                                                    SeriesTextBlock(
                                                        heading = null,
                                                        text = episode.data.overview,
                                                        textMaxWidth = 457.dp,
                                                        maxLines = 3,
                                                        buttons = {
                                                            ButtonRow(
                                                                playLabel =
                                                                    episode.data.indexNumber?.let {
                                                                        stringResource(
                                                                            R.string.play_episode_n,
                                                                            it,
                                                                        )
                                                                    }
                                                                        ?: stringResource(R.string.play),
                                                                onPlay = { playEpisode(episode) },
                                                                rowPosition = OVERVIEW_ROW,
                                                                episode = focusedEpisode to episode,
                                                            )
                                                        },
                                                        modifier =
                                                            Modifier
                                                                .padding(start = rowStart)
                                                                .focusRequester(focusRequesters[OVERVIEW_ROW])
                                                                .onSizeChanged {
                                                                    val height = with(density) { it.height.toDp() }
                                                                    if (height > episodeBlockHeight) episodeBlockHeight = height
                                                                },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            cast.letNotEmpty { list ->
                                PersonRow(
                                    people = list,
                                    title = if (episodePeople != null) R.string.cast_in_episode_title else R.string.cast_title,
                                    showAppearances = true,
                                    extraStart = if (episodePeople != null) episodePeopleIndent else 0.dp,
                                    onClick = {
                                        position = PEOPLE_ROW
                                        onClickPerson.invoke(it)
                                    },
                                    onLongClick = { _, person ->
                                        position = PEOPLE_ROW
                                        onShowContextMenu.invoke(personMenu(person, actions))
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesters[PEOPLE_ROW]),
                                )
                            }
                            crew.letNotEmpty { list ->
                                PersonRow(
                                    people = list,
                                    title =
                                        if (episodePeople !=
                                            null
                                        ) {
                                            R.string.behind_the_camera_in_episode
                                        } else {
                                            R.string.behind_the_camera
                                        },
                                    showAppearances = true,
                                    extraStart = if (episodePeople != null) episodePeopleIndent else 0.dp,
                                    onClick = {
                                        position = CREW_ROW
                                        onClickPerson.invoke(it)
                                    },
                                    onLongClick = { _, person ->
                                        position = CREW_ROW
                                        onShowContextMenu.invoke(personMenu(person, actions))
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequesters[CREW_ROW]),
                                )
                            }
                            if (extras.isNotEmpty()) {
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
                            // The collections it's in, below the cast and above similar titles
                            InCollectionsRow(series.id, Modifier.fillMaxWidth())
                            if (similar.isNotEmpty()) {
                                ItemRow(
                                    title = stringResource(R.string.more_like_this),
                                    items = similar,
                                    onClickItem = { index, item ->
                                        position = SIMILAR_ROW
                                        onClickItem.invoke(index, item)
                                    },
                                    onLongClickItem = { index, item ->
                                        position = SIMILAR_ROW
                                        onShowContextMenu.invoke(
                                            ContextMenu.ForBaseItem(
                                                fromLongClick = true,
                                                item = item,
                                                chosenStreams = null,
                                                showGoTo = true,
                                                showStreamChoices = false,
                                                canDelete = false,
                                                canRemoveContinueWatching = false,
                                                canRemoveNextUp = false,
                                                actions = actions,
                                            ),
                                        )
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
                                            .focusRequester(focusRequesters[SIMILAR_ROW]),
                                )
                            }
                            if (discovered.isNotEmpty()) {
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
        openInsight?.let { card ->
            InsightDialog(
                cards = dialogCards,
                startIndex = dialogCards.indexOf(card),
                onDismissRequest = { openInsight = null },
            )
        }
    }
}

private fun personMenu(
    person: Person,
    actions: ContextMenuActions,
) = ContextMenu.ForPerson(
    fromLongClick = true,
    person = person,
    actions =
        PersonContextActions(
            navigateTo = actions.navigateTo,
            onClickFavorite = actions.onClickFavorite,
        ),
)

private const val HEADER_ROW = 0
private const val INSIGHTS_ROW = HEADER_ROW + 1
private const val TABS_ROW = INSIGHTS_ROW + 1
private const val SEASONS_ROW = TABS_ROW + 1
private const val OVERVIEW_ROW = SEASONS_ROW + 1
private const val PEOPLE_ROW = OVERVIEW_ROW + 1
private const val CREW_ROW = PEOPLE_ROW + 1
private const val EXTRAS_ROW = CREW_ROW + 1
private const val SIMILAR_ROW = EXTRAS_ROW + 1
private const val DISCOVER_ROW = SIMILAR_ROW + 1
private const val SEASON_LIST_ROW = DISCOVER_ROW + 1

private const val EPISODES_TAB = 0
private const val OVERVIEW_TAB = 1

@Composable
fun SeriesDetailsHeader(
    series: BaseItem,
    overview: String?,
    // What is known about the next season, right under the plot
    renewal: SeriesRenewal?,
    // For "2 seasons" in the line under the title
    seasonCount: Int?,
    showLogo: Boolean,
    overviewOnClick: () -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
) {
    OnBackdropHeader {
        // Laid out like the header above the rows on the home page: the title, then the quick
        // details and the plot, at the same gaps and width
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.block),
            modifier = modifier,
        ) {
            TitleOrLogo(
                item = series,
                showLogo = showLogo,
                logoMaxHeight = HeaderUtils.detailLogoMaxHeight,
                modifier =
                    Modifier
                        .padding(start = HeaderUtils.startPadding)
                        .width(FluidLayout.headlineWidth()),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier =
                    Modifier
                        .padding(start = HeaderUtils.startPadding)
                        .width(FluidLayout.headlineWidth()),
            ) {
                // "2025 · Comedy · 2 seasons · Network", then the age rating and the star rating
                val year = series.data.productionYear?.toString()
                val genre = series.data.genres?.firstOrNull()
                val seasons = seasonCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.season_count, it, it) }
                // The TV channel or streaming service: Jellyfin lists a series' networks first
                // among its studios
                val network =
                    series.data.studios
                        ?.firstOrNull()
                        ?.name
                        ?.takeIf { it.isNotBlank() }
                val basic =
                    remember(year, genre, seasons, network) {
                        buildAnnotatedString {
                            listOfNotNull(year, genre, seasons, network).forEachIndexed { index, part ->
                                if (index > 0) dot()
                                append(part)
                            }
                        }
                    }
                QuickDetails(series.ui.quickDetails.copy(basic = basic), null)
                overview?.let {
                    OverviewText(
                        overview = it,
                        // Shorter when the renewal line sits under it
                        maxLines = if (renewal?.line != null) 2 else 3,
                        onClick = overviewOnClick,
                        textBoxHeight = Dp.Unspecified,
                        // The text (not its focus background) lines up with the title, and stops
                        // at the same line length as on the home page
                        modifier =
                            Modifier
                                .offset(x = -Spacing.sm)
                                .widthIn(max = FluidLayout.plotWidth())
                                .onFocusChanged(onFocusChanged),
                    )
                }
                renewal?.let { SeriesRenewalLine(renewal = it) }
            }
        }
    }
}

fun buildDialogForSeason(
    resources: Resources,
    s: BaseItem,
    canDelete: Boolean,
    onClickItem: (BaseItem) -> Unit,
    markPlayed: (Boolean) -> Unit,
    onClickPlay: (Boolean) -> Unit,
    onClickDelete: (BaseItem) -> Unit,
): DialogParams {
    val items =
        buildList {
            add(
                DialogItem(resources.getString(R.string.go_to), Icons.Default.PlayArrow) {
                    onClickItem.invoke(s)
                },
            )
            if (s.data.userData?.played == true) {
                add(
                    DialogItem(resources.getString(R.string.mark_unwatched), R.string.fa_eye) {
                        markPlayed.invoke(false)
                    },
                )
            } else {
                add(
                    DialogItem(resources.getString(R.string.mark_watched), R.string.fa_eye_slash) {
                        markPlayed.invoke(true)
                    },
                )
            }
            add(
                DialogItem(
                    resources.getString(R.string.play),
                    Icons.Default.PlayArrow,
                ) {
                    onClickPlay.invoke(false)
                },
            )
            if (canDelete) {
                add(
                    DialogItem(
                        resources.getString(R.string.delete),
                        Icons.Default.Delete,
                        iconColor = Color.Red.copy(alpha = .8f),
                    ) {
                        onClickDelete.invoke(s)
                    },
                )
            }
        }
    return DialogParams(
        title = s.name ?: resources.getString(R.string.tv_season),
        fromLongClick = true,
        items = items,
    )
}

/** [first], then [then], without copying [first] */
private class FollowedBy(
    private val first: List<BaseItem?>,
    private val then: List<BaseItem>,
) : AbstractList<BaseItem?>() {
    override val size: Int get() = first.size + then.size

    override fun get(index: Int): BaseItem? = if (index < first.size) first[index] else then[index - first.size]
}
