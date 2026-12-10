package com.github.damontecres.wholphin.ui.detail.series

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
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
                seasons = state.seasons,
                episodes = state.episodes,
                trailers = state.trailers,
                extras = state.extras,
                people = state.people,
                similar = state.similar,
                insights = state.insights,
                nextUp = state.nextUp,
                renewal = state.renewal,
                peopleInEpisode = state.peopleInEpisode,
                onEpisodeChosen = viewModel::lookupPeopleInEpisode,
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
                onSelectSeason = { viewModel.loadEpisodes(it.id, it.indexNumber) },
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
    seasons: List<BaseItem?>,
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
    initialSeasonEpisode: SeasonEpisodeIds?,
    miniseries: Boolean,
    played: Boolean,
    favorite: Boolean,
    canDelete: Boolean,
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

    var position by rememberInt()
    val focusRequesters = remember { List(DISCOVER_ROW + 1) { FocusRequester() } }
    RequestOrRestoreFocus(focusRequesters.getOrNull(position))

    // While focus is in the first screen or in the block right under it (tabs, episodes, text and
    // buttons) the page decides where it scrolls; further down the rows scroll the usual way
    val listState = rememberLazyListState()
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
        (nextUp?.resumeMs ?: 0L) > 0L ||
            series.data.userData?.let {
                !it.played && ((it.playedPercentage ?: 0.0) > 0.0 || (it.playbackPositionTicks ?: 0L) > 0L)
            } == true ||
            (nextUp?.data?.indexNumber ?: 1) > 1 ||
            (nextUp?.data?.parentIndexNumber ?: 1) > 1

    // 0 is the overview tab, then one per season
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var focusEpisodesWhenLoaded by remember { mutableStateOf(false) }
    // Opened for an episode or season: straight to its season's tab (or a miniseries' episodes),
    // with the episode in focus
    var openedForEpisode by rememberSaveable { mutableStateOf(false) }
    // Runs again as the seasons arrive: they are often not loaded yet when the page opens
    LaunchedEffect(initialSeasonEpisode, miniseries, seasons) {
        val target = initialSeasonEpisode ?: return@LaunchedEffect
        if (openedForEpisode) return@LaunchedEffect
        if (!miniseries) {
            if (seasons.isEmpty()) return@LaunchedEffect
            val index =
                seasons
                    .indexOfFirst { it?.id == target.seasonId }
                    .takeIf { it >= 0 }
                    ?: seasons.indexOfFirst { it?.indexNumber != null && it.indexNumber == target.seasonNumber }
            // Not among the seasons loaded so far: wait for the rest
            if (index < 0 && seasons.any { it == null }) return@LaunchedEffect
            if (index >= 0) selectedTab = index + 1
        }
        openedForEpisode = true
        focusEpisodesWhenLoaded = true
    }
    // Back from a season's tab goes to the overview tab first
    BackHandler(enabled = selectedTab != 0 && !miniseries) {
        selectedTab = 0
        position = TABS_ROW
        focusRequesters[TABS_ROW].tryRequestFocus()
    }
    val tabLabels =
        remember(seasons, resources) {
            listOf(resources.getString(R.string.series_overview_tab)) +
                seasons.map { it?.name ?: resources.getString(R.string.tv_season) }
        }
    // Coming down from the top of the page onto the overview tab: the series' backdrop
    LaunchedEffect(topBlockHasFocus) {
        if (topBlockHasFocus && selectedTab == 0 && !miniseries) onShowOverview()
    }
    LaunchedEffect(selectedTab) {
        // Waits a moment, so moving quickly across the tabs doesn't load every season
        delay(200)
        val season = seasons.getOrNull(selectedTab - 1)
        // The overview tab, once focus is down at the tabs, shows the series' backdrop. At the top
        // of the page the season to continue in sets it instead
        if (season != null) {
            onSelectSeason(season)
        } else if (!miniseries && topBlockHasFocus) {
            onShowOverview()
        }
    }
    val episodeList = (episodes as? EpisodeList.Success)
    var focusedEpisode by remember(episodeList?.seasonId) { mutableIntStateOf(episodeList?.initialEpisodeIndex ?: 0) }
    // In a miniseries: an episode was chosen in the row, so its plot shows below
    var miniEpisodeChosen by remember { mutableStateOf(false) }
    // The chosen episode's cast and crew while an episode is chosen, else the series'
    val chosenEpisode =
        (episodes as? EpisodeList.Success)
            ?.episodes
            ?.getOrNull(focusedEpisode)
            ?.takeIf { if (miniseries) miniEpisodeChosen else selectedTab > 0 }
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
    // A season was chosen on the root view: focus moves to its episodes once they are there
    LaunchedEffect(episodeList?.seasonId, focusEpisodesWhenLoaded) {
        val wanted = if (miniseries) episodeList?.seasonId else seasons.getOrNull(selectedTab - 1)?.id
        if (focusEpisodesWhenLoaded && episodeList != null && episodeList.seasonId == wanted) {
            focusEpisodesWhenLoaded = false
            // The episodes are below the first screen, so not laid out yet: scroll there first
            listState.scrollToItem(1)
            withFrameNanos { }
            delay(50)
            position = SEASONS_ROW
            focusRequesters[SEASONS_ROW].tryRequestFocus()
        }
    }
    // A miniseries lists its episodes straight away, also when it has a specials season
    LaunchedEffect(miniseries, seasons) {
        if (miniseries && episodeList == null) {
            (seasons.firstOrNull { (it?.indexNumber ?: 0) > 0 } ?: seasons.firstOrNull())?.let(onSelectSeason)
        }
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
                ExpandableFaButton(
                    title = if (episodePlayed) R.string.mark_unwatched else R.string.mark_watched,
                    iconStringRes = if (episodePlayed) R.string.fa_eye else R.string.fa_eye_slash,
                    onClick = { episodeWatchOnClick(index, item) },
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
                        // top, the insights at the bottom
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = screenHeight)
                                    .onFocusChanged {
                                        // Back up from the seasons and episodes: the page's own backdrop again
                                        if (it.hasFocus && !firstScreenHasFocus) onShowTop()
                                        firstScreenHasFocus = it.hasFocus
                                    },
                        ) {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .pageSidePadding(),
                            ) {
                                SeriesDetailsHeader(
                                    series = series,
                                    overview = insights?.plotShort ?: series.data.overview,
                                    renewal = renewal,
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
                                            .padding(top = HeaderUtils.topPadding, bottom = Spacing.lg),
                                )
                                if (nextUp != null) {
                                    SeriesContinueBlock(
                                        episode = nextUp,
                                        started = started,
                                        miniseries = miniseries,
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
                                            .padding(top = Spacing.xl - Spacing.sm, bottom = Spacing.xl - Spacing.sm)
                                            .focusRequester(focusRequesters[INSIGHTS_ROW]),
                                )
                            }
                        }
                    }
                }
                // Everything below the first screen, together on the row panel
                item {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringIntoViewSpec) {
                        DetailRowsGroup {
                            // Tabs, episodes, the text and the buttons: focus here puts this block
                            // at the top of the screen
                            Column(
                                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = Spacing.md)
                                        .onFocusChanged { topBlockHasFocus = it.hasFocus },
                            ) {
                                if (miniseries) {
                                    val all = episodeList?.episodes.orEmpty()
                                    SeriesEpisodeRow(
                                        episodes = all,
                                        // The chosen episode as large as on a season's tab
                                        growOnFocus = true,
                                        currentIndex = if (miniEpisodeChosen) focusedEpisode else -1,
                                        onClick = { _, item ->
                                            position = SEASONS_ROW
                                            playEpisode(item)
                                        },
                                        onLongClick = { index, item ->
                                            position = SEASONS_ROW
                                            onLongClickItem(index, item)
                                        },
                                        onFocusEpisode = {
                                            focusedEpisode = it
                                            miniEpisodeChosen = true
                                            position = SEASONS_ROW
                                            scrollToTopBlock()
                                        },
                                        leading = {
                                            SeriesInfoCard(
                                                series = series,
                                                countText =
                                                    all.size.takeIf { it > 0 }?.let {
                                                        resources.getQuantityString(
                                                            R.plurals.episode_count,
                                                            it,
                                                            it,
                                                        )
                                                    },
                                                onClick = { dialogCards.firstOrNull()?.let { openInsight = it } ?: overviewOnClick() },
                                                onFocusChanged = {
                                                    if (it.isFocused) {
                                                        // Back on the series: its consensus below again
                                                        miniEpisodeChosen = false
                                                        position = SEASONS_ROW
                                                        scrollToTopBlock()
                                                    }
                                                },
                                            )
                                        },
                                        modifier =
                                            Modifier
                                                .padding(top = Spacing.lg)
                                                .focusRequester(focusRequesters[SEASONS_ROW]),
                                    )
                                    // The chosen episode's plot and buttons, as on a season's tab; the
                                    // series' consensus while the series card has focus
                                    val chosen = all.getOrNull(focusedEpisode)?.takeIf { miniEpisodeChosen }
                                    if (chosen != null) {
                                        SeriesTextBlock(
                                            heading = null,
                                            text = chosen.data.overview,
                                            buttons = {
                                                ButtonRow(
                                                    playLabel =
                                                        chosen.data.indexNumber?.let { stringResource(R.string.play_episode_n, it) }
                                                            ?: stringResource(R.string.play),
                                                    onPlay = { playEpisode(chosen) },
                                                    rowPosition = OVERVIEW_ROW,
                                                    episode = focusedEpisode to chosen,
                                                )
                                            },
                                            modifier =
                                                Modifier
                                                    .padding(start = HeaderUtils.startPadding)
                                                    .focusRequester(focusRequesters[OVERVIEW_ROW]),
                                        )
                                    } else {
                                        SeriesTextBlock(
                                            heading = insights?.consensus?.let { consensusHeading(insights) },
                                            // Without Media Insights, the series' own overview
                                            text = insights?.consensus ?: series.data.overview,
                                            buttons = {
                                                ButtonRow(nextUpPlayLabel, { playOnClick(false) }, OVERVIEW_ROW, null)
                                            },
                                            modifier =
                                                Modifier
                                                    .padding(start = HeaderUtils.startPadding)
                                                    .focusRequester(focusRequesters[OVERVIEW_ROW]),
                                        )
                                    }
                                } else {
                                    SeasonTabs(
                                        labels = tabLabels,
                                        selected = selectedTab,
                                        onSelect = { selectedTab = it },
                                        onFocusChanged = {
                                            if (it.hasFocus) {
                                                position = TABS_ROW
                                                scrollToTopBlock()
                                            }
                                        },
                                        modifier = Modifier.focusRequester(focusRequesters[TABS_ROW]),
                                    )
                                    if (selectedTab == 0) {
                                        // The root page: the consensus and the buttons, with the seasons' posters beside them
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = HeaderUtils.startPadding),
                                        ) {
                                            SeriesTextBlock(
                                                heading = insights?.consensus?.let { consensusHeading(insights) },
                                                text = insights?.consensus ?: series.data.overview,
                                                buttons = {
                                                    ButtonRow(nextUpPlayLabel, { playOnClick(false) }, OVERVIEW_ROW, null)
                                                },
                                                // What is known about the next season, also under the consensus
                                                below =
                                                    renewal?.let {
                                                        @Composable {
                                                            SeriesRenewalLine(
                                                                renewal = it,
                                                                modifier = Modifier.padding(top = Spacing.sm),
                                                            )
                                                        }
                                                    },
                                                modifier = Modifier.focusRequester(focusRequesters[OVERVIEW_ROW]),
                                            )
                                            FranchiseCarousel(
                                                movies = seasons,
                                                title = stringResource(R.string.tv_seasons) + " (${seasons.size})",
                                                posterHeight = 146.dp,
                                                onClick = { index, _ ->
                                                    // Over to this season's tab, its episodes in focus
                                                    selectedTab = index + 1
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
                                                modifier =
                                                    Modifier
                                                        .weight(1f)
                                                        .focusRequester(focusRequesters[SEASONS_ROW]),
                                            )
                                        }
                                    } else {
                                        val seasonEpisodes = episodeList?.episodes.orEmpty()
                                        SeriesEpisodeRow(
                                            episodes = seasonEpisodes,
                                            growOnFocus = true,
                                            currentIndex = focusedEpisode,
                                            onClick = { _, item ->
                                                position = SEASONS_ROW
                                                playEpisode(item)
                                            },
                                            onLongClick = { index, item ->
                                                position = SEASONS_ROW
                                                onLongClickItem(index, item)
                                            },
                                            onFocusEpisode = {
                                                focusedEpisode = it
                                                position = SEASONS_ROW
                                                scrollToTopBlock()
                                            },
                                            modifier = Modifier.focusRequester(focusRequesters[SEASONS_ROW]),
                                        )
                                        seasonEpisodes.getOrNull(focusedEpisode)?.let { episode ->
                                            SeriesTextBlock(
                                                heading = null,
                                                text = episode.data.overview,
                                                buttons = {
                                                    ButtonRow(
                                                        playLabel =
                                                            episode.data.indexNumber?.let { stringResource(R.string.play_episode_n, it) }
                                                                ?: stringResource(R.string.play),
                                                        onPlay = { playEpisode(episode) },
                                                        rowPosition = OVERVIEW_ROW,
                                                        episode = focusedEpisode to episode,
                                                    )
                                                },
                                                modifier =
                                                    Modifier
                                                        .padding(start = HeaderUtils.startPadding)
                                                        .focusRequester(focusRequesters[OVERVIEW_ROW]),
                                            )
                                        }
                                    }
                                }
                            }
                            cast.letNotEmpty { list ->
                                PersonRow(
                                    people = list,
                                    title = if (episodePeople != null) R.string.cast_in_episode_title else R.string.cast_title,
                                    showAppearances = true,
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

@Composable
fun SeriesDetailsHeader(
    series: BaseItem,
    overview: String?,
    // What is known about the next season, right under the plot
    renewal: SeriesRenewal?,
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
                QuickDetails(series.ui.quickDetails, null)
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
