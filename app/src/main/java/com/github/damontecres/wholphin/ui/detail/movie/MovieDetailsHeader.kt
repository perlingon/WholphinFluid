package com.github.damontecres.wholphin.ui.detail.movie

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.damontecres.wholphin.data.ChosenStreams
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.ui.components.GenreText
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.QuickDetails
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.components.VideoStreamDetails
import com.github.damontecres.wholphin.ui.letNotEmpty
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.theme.Spacing

@Composable
fun MovieDetailsHeader(
    preferences: UserPreferences,
    movie: BaseItem,
    chosenStreams: ChosenStreams?,
    modifier: Modifier = Modifier,
) {
    OnBackdropHeader {
        val dto = movie.data
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = modifier,
        ) {
            // Title
            TitleOrLogo(
                item = movie,
                showLogo = preferences.appPreferences.interfacePreferences.showLogos,
                logoMaxHeight = HeaderUtils.detailLogoMaxHeight,
                modifier =
                    Modifier
                        .fillMaxWidth(.75f)
                        .padding(start = HeaderUtils.startPadding),
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.fillMaxWidth(.60f),
            ) {
                // The time left and end time sit beside the play button instead, and the ratings
                // under the poster
                QuickDetails(
                    movie.ui.quickDetails.let {
                        it.copy(basic = it.basicWithoutRuntime, communityRating = null, criticRating = null)
                    },
                    null,
                    Modifier.padding(start = HeaderUtils.startPadding),
                )

                dto.genres?.letNotEmpty {
                    GenreText(it, Modifier.padding(start = HeaderUtils.startPadding))
                }

                VideoStreamDetails(
                    chosenStreams = chosenStreams,
                    numberOfVersions = movie.data.mediaSourceCount ?: 0,
                    modifier =
                        Modifier.padding(
                            start = HeaderUtils.startPadding,
                            top = Spacing.xs,
                        ),
                )
            }
        }
    }
}
