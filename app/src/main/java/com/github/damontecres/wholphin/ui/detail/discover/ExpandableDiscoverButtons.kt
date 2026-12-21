package com.github.damontecres.wholphin.ui.detail.discover

import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.Dp
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.SeerrAvailability
import com.github.damontecres.wholphin.data.model.Trailer
import com.github.damontecres.wholphin.ui.components.ExpandableFaButton
import com.github.damontecres.wholphin.ui.components.ExpandablePlayButton
import com.github.damontecres.wholphin.ui.components.TrailerButton
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import kotlin.time.Duration

@Composable
fun ExpandableDiscoverButtons(
    canRequest: Boolean,
    canCancel: Boolean,
    canManageBlocklist: Boolean,
    availability: SeerrAvailability,
    trailers: List<Trailer>?,
    requestOnClick: () -> Unit,
    cancelOnClick: () -> Unit,
    goToOnClick: () -> Unit,
    moreOnClick: () -> Unit,
    toggleBlocklistOnClick: () -> Unit,
    trailerOnClick: (Trailer) -> Unit,
    buttonOnFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
    pendingOnClick: () -> Unit = {},
    // Where the first button starts, as on the app's own detail pages
    startPadding: Dp = Spacing.sm,
) {
    val firstFocus = remember { FocusRequester() }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        contentPadding =
            PaddingValues(
                start = startPadding,
                end = Spacing.sm,
                top = Spacing.sm,
                bottom = Spacing.sm,
            ),
        modifier =
            modifier
                .focusGroup()
                .focusRestorer(firstFocus),
    ) {
        val action = discoverPrimaryAction(availability, canRequest, canManageBlocklist)
        item("first") {
            ExpandableFaButton(
                title = action.title,
                iconStringRes = action.icon,
                enabled = action.enabled,
                onClick = {
                    onDiscoverPrimaryClick(
                        availability = availability,
                        canManageBlocklist = canManageBlocklist,
                        requestOnClick = requestOnClick,
                        pendingOnClick = pendingOnClick,
                        goToOnClick = goToOnClick,
                        toggleBlocklistOnClick = toggleBlocklistOnClick,
                    )
                },
                modifier =
                    Modifier
                        .focusRequester(firstFocus)
                        .onFocusChanged(buttonOnFocusChanged),
            )
        }
        if (availability == SeerrAvailability.PARTIALLY_AVAILABLE) {
            item("request_partial") {
                ExpandableFaButton(
                    title = R.string.request,
                    iconStringRes = R.string.fa_download,
                    onClick = {
                        requestOnClick.invoke()
                    },
                    enabled = availability == SeerrAvailability.PARTIALLY_AVAILABLE,
                    modifier =
                        Modifier
                            .onFocusChanged(buttonOnFocusChanged),
                )
            }
        }

        if (canCancel) {
            item("cancel") {
                ExpandablePlayButton(
                    title = R.string.cancel,
                    icon = Icons.Default.Delete,
                    onClick = {
                        firstFocus.tryRequestFocus()
                        cancelOnClick.invoke()
                    },
                    resume = Duration.ZERO,
                    enabled = canCancel,
                    modifier =
                        Modifier
                            .onFocusChanged(buttonOnFocusChanged),
                )
            }
        }

        if (canManageBlocklist && availability != SeerrAvailability.BLOCKLISTED) {
            item("blocklist") {
                ExpandableFaButton(
                    title = R.string.blocklist_verb,
                    iconStringRes = R.string.fa_xmark,
                    onClick = {
                        firstFocus.tryRequestFocus()
                        toggleBlocklistOnClick.invoke()
                    },
                    enabled = canManageBlocklist && availability != SeerrAvailability.BLOCKLISTED,
                    modifier =
                        Modifier
                            .onFocusChanged(buttonOnFocusChanged),
                )
            }
        }

        if (trailers != null) {
            item("trailers") {
                TrailerButton(
                    trailers = trailers,
                    trailerOnClick = trailerOnClick,
                    modifier = Modifier.onFocusChanged(buttonOnFocusChanged),
                )
            }
        }

        // More button
        // No functionality yet
//        item("more") {
//            ExpandablePlayButton(
//                R.string.more,
//                Duration.ZERO,
//                Icons.Default.MoreVert,
//                { moreOnClick.invoke() },
//                Modifier
//                    .onFocusChanged(buttonOnFocusChanged),
//            )
//        }
    }
}

/** The label, icon and enabled state of the first Discover button (request, pending, go to…) */
data class DiscoverPrimaryAction(
    @param:StringRes val title: Int,
    @param:StringRes val icon: Int,
    val enabled: Boolean,
)

fun discoverPrimaryAction(
    availability: SeerrAvailability,
    canRequest: Boolean,
    canManageBlocklist: Boolean,
): DiscoverPrimaryAction {
    val title =
        when (availability) {
            SeerrAvailability.UNKNOWN -> R.string.request

            SeerrAvailability.PENDING,
            SeerrAvailability.PROCESSING,
            -> R.string.pending

            SeerrAvailability.PARTIALLY_AVAILABLE,
            SeerrAvailability.AVAILABLE,
            -> R.string.go_to

            // TODO
            SeerrAvailability.DELETED -> R.string.delete

            SeerrAvailability.BLOCKLISTED -> R.string.blocklisted
        }
    val icon =
        when (availability) {
            SeerrAvailability.UNKNOWN -> R.string.fa_download

            SeerrAvailability.PENDING,
            SeerrAvailability.PROCESSING,
            -> R.string.fa_clock

            SeerrAvailability.PARTIALLY_AVAILABLE,
            SeerrAvailability.AVAILABLE,
            -> R.string.fa_play

            SeerrAvailability.DELETED -> R.string.fa_video

            SeerrAvailability.BLOCKLISTED -> R.string.fa_xmark
        }
    val enabled =
        when (availability) {
            SeerrAvailability.UNKNOWN -> canRequest

            SeerrAvailability.PENDING,
            SeerrAvailability.PROCESSING,
            SeerrAvailability.PARTIALLY_AVAILABLE,
            SeerrAvailability.AVAILABLE,
            -> true

            SeerrAvailability.BLOCKLISTED -> canManageBlocklist

            SeerrAvailability.DELETED,
            -> false
        }
    return DiscoverPrimaryAction(title, icon, enabled)
}

fun onDiscoverPrimaryClick(
    availability: SeerrAvailability,
    canManageBlocklist: Boolean,
    requestOnClick: () -> Unit,
    pendingOnClick: () -> Unit,
    goToOnClick: () -> Unit,
    toggleBlocklistOnClick: () -> Unit,
) {
    when (availability) {
        SeerrAvailability.UNKNOWN -> {
            requestOnClick.invoke()
        }

        SeerrAvailability.PENDING,
        SeerrAvailability.PROCESSING,
        -> {
            pendingOnClick.invoke()
        }

        SeerrAvailability.PARTIALLY_AVAILABLE,
        SeerrAvailability.AVAILABLE,
        -> {
            goToOnClick.invoke()
        }

        SeerrAvailability.BLOCKLISTED -> {
            if (canManageBlocklist) toggleBlocklistOnClick.invoke()
        }

        SeerrAvailability.DELETED,
        -> {
            // TODO
        }
    }
}
