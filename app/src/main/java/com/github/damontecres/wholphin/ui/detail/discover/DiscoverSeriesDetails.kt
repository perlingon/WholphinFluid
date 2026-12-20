package com.github.damontecres.wholphin.ui.detail.discover

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.api.seerr.model.TvDetails
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.DiscoverRating
import com.github.damontecres.wholphin.data.model.SeerrAvailability
import com.github.damontecres.wholphin.data.model.SeerrPermission
import com.github.damontecres.wholphin.data.model.Trailer
import com.github.damontecres.wholphin.data.model.canRequestTv
import com.github.damontecres.wholphin.data.model.hasPermission
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.services.SeerrUserConfig
import com.github.damontecres.wholphin.services.TrailerService
import com.github.damontecres.wholphin.services.jellyfinId
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.components.DialogItem
import com.github.damontecres.wholphin.ui.components.DialogParams
import com.github.damontecres.wholphin.ui.components.DialogPopup
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.LoadingPage
import com.github.damontecres.wholphin.ui.components.OverviewText
import com.github.damontecres.wholphin.ui.components.QuickDetailsText
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialog
import com.github.damontecres.wholphin.ui.data.ItemDetailsDialogInfo
import com.github.damontecres.wholphin.ui.detail.series.SeriesTextBlock
import com.github.damontecres.wholphin.ui.listToDotString
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.util.DataLoadingState
import com.github.damontecres.wholphin.util.successValue
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import java.util.Locale

@Composable
fun DiscoverSeriesDetails(
    preferences: UserPreferences,
    destination: Destination.DiscoveredItem,
    modifier: Modifier = Modifier,
    viewModel: DiscoverSeriesViewModel =
        hiltViewModel<DiscoverSeriesViewModel, DiscoverSeriesViewModel.Factory>(
            creationCallback = { it.create(destination.item) },
        ),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by viewModel.state.collectAsState()
    val requestEnabled by viewModel.requestEnabled.collectAsState()
    val request4kEnabled by viewModel.request4kEnabled.collectAsState()

    var overviewDialog by remember { mutableStateOf<ItemDetailsDialogInfo?>(null) }
    var seasonDialog by remember { mutableStateOf<DialogParams?>(null) }
    var moreDialog by remember { mutableStateOf<DialogParams?>(null) }
    var showRequestSeasonDialog by remember { mutableStateOf(false) }
    // The season picked in the seasons row, ticked when the request dialog opens
    var preselectedSeason by remember { mutableStateOf<Int?>(null) }

    when (val st = state.tvSeries) {
        is DataLoadingState.Error -> {
            ErrorMessage(st, modifier)
        }

        DataLoadingState.Loading,
        DataLoadingState.Pending,
        -> {
            LoadingPage(modifier)
        }

        is DataLoadingState.Success<TvDetails> -> {
            val item = st.data
            val userConfig by viewModel.userConfig.collectAsState(null)
            DiscoverSeriesDetailsContent(
                preferences = preferences,
                series = item,
                availability = state.availability,
                userConfig = userConfig,
                rating = state.rating,
                canCancel = state.canCancelRequest,
                seasons = state.seasons,
                people = state.people,
                crew = state.crew,
                similar = state.similar,
                recommended = state.recommended,
                modifier = modifier,
                onClickItem = { index, item ->
                    viewModel.navigateTo(Destination.DiscoveredItem(item))
                },
                onClickPerson = {
                    viewModel.navigateTo(Destination.DiscoveredItem(it))
                },
                goToOnClick = {
                    viewModel.goTo(item.mediaInfo, BaseItemKind.SERIES)
                },
                overviewOnClick = {
                    overviewDialog =
                        ItemDetailsDialogInfo(
                            title = item.name ?: resources.getString(R.string.unknown),
                            overview = item.overview,
                            genres = item.genres?.mapNotNull { it.name }.orEmpty(),
                            files = listOf(),
                        )
                },
                trailerOnClick = {
                    TrailerService.onClick(context, it, viewModel::navigateTo)
                },
                trailers = state.trailers,
                requestOnClick = {
                    viewModel.requestOnClick()
                    preselectedSeason = null
                    showRequestSeasonDialog = true
                },
                seasonCards = state.seasonCards,
                onClickSeason = { season ->
                    if (season.availability == SeerrAvailability.AVAILABLE) {
                        // Already in the library: to the series there
                        viewModel.goTo(item.mediaInfo, BaseItemKind.SERIES)
                    } else {
                        viewModel.requestOnClick()
                        preselectedSeason = season.seasonNumber
                        showRequestSeasonDialog = true
                    }
                },
                cancelOnClick = {
                    item.id?.let { viewModel.cancelRequest(it) }
                },
                moreOnClick = {
                },
                onLongClickPerson = { _, _ -> },
                onLongClickSimilar = { _, _ -> },
                toggleBlocklistOnClick = { viewModel.toggleBlocklist() },
            )
        }
    }
    overviewDialog?.let { info ->
        ItemDetailsDialog(
            info = info,
            showFilePath = false,
            onDismissRequest = { overviewDialog = null },
        )
    }
    seasonDialog?.let { params ->
        DialogPopup(
            showDialog = true,
            title = params.title,
            dialogItems = params.items,
            waitToLoad = params.fromLongClick,
            onDismissRequest = { seasonDialog = null },
        )
    }
    moreDialog?.let { params ->
        DialogPopup(
            showDialog = true,
            title = params.title,
            dialogItems = params.items,
            onDismissRequest = { moreDialog = null },
            dismissOnClick = true,
            waitToLoad = params.fromLongClick,
        )
    }
    if (showRequestSeasonDialog) {
        RequestSeasonsDialog(
            id = state.tvSeries.successValue?.id ?: -1,
            title = state.tvSeries.successValue?.name ?: "",
            seasons = state.seasons,
            seasons4k = state.seasons4k,
            requestEnabled = requestEnabled,
            request4kEnabled = request4kEnabled,
            onSubmit = {
                showRequestSeasonDialog = false
                viewModel.request(it)
            },
            loading = state.profileLoading,
            data = state.requestData,
            onDismissRequest = { showRequestSeasonDialog = false },
            preselectedSeason = preselectedSeason,
        )
    }
}

@Composable
fun DiscoverSeriesDetailsContent(
    preferences: UserPreferences,
    userConfig: SeerrUserConfig?,
    series: TvDetails,
    availability: SeerrAvailability,
    rating: DiscoverRating?,
    canCancel: Boolean,
    seasons: List<RequestSeason>,
    similar: List<DiscoverItem>,
    recommended: List<DiscoverItem>,
    trailers: List<Trailer>,
    people: List<DiscoverItem>,
    crew: List<DiscoverItem>,
    seasonCards: List<DiscoverSeasonCard>,
    onClickSeason: (DiscoverSeasonCard) -> Unit,
    requestOnClick: () -> Unit,
    cancelOnClick: () -> Unit,
    trailerOnClick: (Trailer) -> Unit,
    overviewOnClick: () -> Unit,
    goToOnClick: () -> Unit,
    moreOnClick: () -> Unit,
    onClickItem: (Int, DiscoverItem) -> Unit,
    onClickPerson: (DiscoverItem) -> Unit,
    onLongClickPerson: (Int, DiscoverItem) -> Unit,
    onLongClickSimilar: (Int, DiscoverItem) -> Unit,
    toggleBlocklistOnClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canRequest = userConfig.canRequestTv
    val canManageBlocklist = userConfig.hasPermission(SeerrPermission.MANAGE_BLOCKLIST)
    DiscoverDetailsLayout(
        firstScreen = { onFocusChanged ->
            DiscoverSeriesDetailsHeader(
                series = series,
                rating = rating,
                overviewOnClick = overviewOnClick,
                onFocusChanged = onFocusChanged,
                showLogo = preferences.appPreferences.interfacePreferences.showLogos,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = HeaderUtils.detailTopPadding),
            )
        },
        primaryAction = discoverPrimaryAction(availability, canRequest, canManageBlocklist),
        primaryOnClick = {
            onDiscoverPrimaryClick(
                availability = availability,
                canManageBlocklist = canManageBlocklist,
                requestOnClick = requestOnClick,
                pendingOnClick = requestOnClick,
                goToOnClick = goToOnClick,
                toggleBlocklistOnClick = toggleBlocklistOnClick,
            )
        },
        panelTop = { panelModifier, buttonOnFocusChanged ->
            // As on the series page's Overview tab: the text with the buttons under it
            SeriesTextBlock(
                heading = null,
                text = series.overview?.takeIf { it.isNotBlank() },
                buttons = {
                    ExpandableDiscoverButtons(
                        availability = availability,
                        requestOnClick = requestOnClick,
                        pendingOnClick = requestOnClick,
                        cancelOnClick = cancelOnClick,
                        moreOnClick = moreOnClick,
                        goToOnClick = goToOnClick,
                        toggleBlocklistOnClick = toggleBlocklistOnClick,
                        buttonOnFocusChanged = buttonOnFocusChanged,
                        canRequest = canRequest,
                        canCancel = canCancel,
                        canManageBlocklist = canManageBlocklist,
                        trailers = trailers,
                        trailerOnClick = trailerOnClick,
                        // Room for the focused button to grow, moved back so the button
                        // lines up with the text, as on the app's own pages
                        startPadding = Spacing.sm,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .offset(x = -Spacing.sm),
                    )
                },
                modifier = panelModifier,
            )
        },
        // One card per season, so each season can be requested on its own
        firstRow =
            seasonCards.takeIf { it.isNotEmpty() }?.let {
                @Composable { rowModifier: Modifier ->
                    DiscoverItemRow(
                        title = stringResource(R.string.tv_seasons),
                        items = seasonCards.map { it.item },
                        onClickItem = { index, _ -> seasonCards.getOrNull(index)?.let(onClickSeason) },
                        onLongClickItem = { _, _ -> },
                        showOverlay = false,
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
}

/**
 * The title, details and plot at the top of a Discover series page, laid out as on the app's own
 * series page (see SeriesDetailsHeader)
 */
@Composable
fun DiscoverSeriesDetailsHeader(
    series: TvDetails,
    rating: DiscoverRating?,
    overviewOnClick: () -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    showLogo: Boolean,
    modifier: Modifier = Modifier,
) {
    OnBackdropHeader {
        val imageUrlService = LocalImageUrlService.current
        val logoImageUrl =
            remember(series) {
                series.mediaInfo?.jellyfinId?.let {
                    imageUrlService.getItemImageUrl(it, ImageType.LOGO)
                }
            }
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.block),
            modifier = modifier,
        ) {
            TitleOrLogo(
                title = series.name,
                logoImageUrl = logoImageUrl,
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
                // "2025 · Comedy · 2 seasons · Network", then the age rating and the ratings, as
                // on the series page
                val resources = LocalResources.current
                val details =
                    remember(series, rating, resources) {
                        val seasonCount =
                            series.seasons
                                ?.count { (it.seasonNumber ?: 0) > 0 }
                                ?.takeIf { it > 0 }
                                ?: series.numberOfSeason
                        buildList {
                            series.firstAirDate
                                ?.take(4)
                                ?.takeIf { it.length == 4 }
                                ?.let(::add)
                            series.genres
                                ?.firstOrNull()
                                ?.name
                                ?.takeIf { it.isNotBlank() }
                                ?.let(::add)
                            seasonCount
                                ?.takeIf { it > 0 }
                                ?.let { add(resources.getQuantityString(R.plurals.season_count, it, it)) }
                            series.networks
                                ?.firstOrNull()
                                ?.name
                                ?.takeIf { it.isNotBlank() }
                                ?.let(::add)
                            val contentRatings = series.contentRatings?.results
                            (
                                contentRatings?.firstOrNull { it.iso31661 == Locale.getDefault().country }
                                    ?: contentRatings?.firstOrNull { it.iso31661 == Locale.US.country }
                                    ?: contentRatings?.firstOrNull()
                            )?.rating
                                ?.takeIf { it.isNotBlank() }
                                ?.let(::add)
                        }.let {
                            listToDotString(
                                it,
                                rating?.audienceRating,
                                rating?.criticRating?.toFloat(),
                            )
                        }
                    }
                QuickDetailsText(details)
                series.overview?.takeIf { it.isNotBlank() }?.let {
                    OverviewText(
                        overview = it,
                        maxLines = 3,
                        onClick = overviewOnClick,
                        textBoxHeight = Dp.Unspecified,
                        // The text (not its focus background) lines up with the title, and stops
                        // at the same line length as on the series page
                        modifier =
                            Modifier
                                .offset(x = -Spacing.sm)
                                .widthIn(max = FluidLayout.plotWidth())
                                .onFocusChanged(onFocusChanged),
                    )
                }
            }
        }
    }
}

fun buildDialogForSeason(
    resources: Resources,
    s: BaseItem,
    onClickItem: (BaseItem) -> Unit,
    markPlayed: (Boolean) -> Unit,
    onClickPlay: (Boolean) -> Unit,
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
        }
    return DialogParams(
        title = s.name ?: resources.getString(R.string.tv_season),
        fromLongClick = true,
        items = items,
    )
}
