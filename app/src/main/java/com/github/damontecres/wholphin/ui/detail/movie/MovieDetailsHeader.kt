package com.github.damontecres.wholphin.ui.detail.movie

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import com.github.damontecres.wholphin.data.ChosenStreams
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.preferences.DisplayToggle
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.QuickDetails
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.components.VideoStreamDetails
import com.github.damontecres.wholphin.ui.dot
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.util.LocalInterfaceCustomization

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
                // One line: year, genres, age rating and the ratings. The time left and end time
                // sit beside the play button instead
                val enabledToggles = LocalInterfaceCustomization.current.enabledDisplayToggles
                val details =
                    remember(movie, dto.genres, enabledToggles) {
                        movie.ui.quickDetails.let {
                            it.copy(
                                basic =
                                    buildAnnotatedString {
                                        append(it.basicWithoutRuntime)
                                        dto.genres?.takeIf { genres -> genres.isNotEmpty() }?.let { genres ->
                                            if (it.basicWithoutRuntime.isNotEmpty()) dot()
                                            append(genres.take(MAX_GENRES).joinToString(", "))
                                        }
                                    },
                                // Last on the line, the two ratings with a space (not a dot)
                                // between them
                                criticRating =
                                    it.criticRating?.let { critic ->
                                        if (it.communityRating != null &&
                                            DisplayToggle.COMMUNITY_RATING in enabledToggles
                                        ) {
                                            buildAnnotatedString {
                                                append("   ")
                                                append(critic.subSequence(critic.indexOf('\u2022') + 3, critic.length))
                                            }
                                        } else {
                                            critic
                                        }
                                    },
                            )
                        }
                    }
                QuickDetails(
                    details,
                    null,
                    Modifier.padding(start = HeaderUtils.startPadding),
                )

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

// At most this many genres in the details line
private const val MAX_GENRES = 3
