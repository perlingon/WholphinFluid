package com.github.damontecres.wholphin.ui.detail.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import com.github.damontecres.wholphin.api.seerr.model.MovieDetails
import com.github.damontecres.wholphin.data.model.DiscoverRating
import com.github.damontecres.wholphin.services.jellyfinId
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.components.GenreText
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.QuickDetailsText
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.formatDuration
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.letNotEmpty
import com.github.damontecres.wholphin.ui.listToDotString
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import com.github.damontecres.wholphin.ui.roundMinutes
import com.github.damontecres.wholphin.ui.theme.Spacing
import org.jellyfin.sdk.model.api.ImageType
import java.util.Locale
import kotlin.time.Duration.Companion.minutes

/**
 * The title and details at the top of a Discover movie page, laid out as on the app's own movie
 * page (see MovieDetailsHeader)
 */
@Composable
fun DiscoverMovieDetailsHeader(
    movie: MovieDetails,
    rating: DiscoverRating?,
    showLogo: Boolean,
    modifier: Modifier = Modifier,
) {
    OnBackdropHeader {
        val imageUrlService = LocalImageUrlService.current
        val logoImageUrl =
            remember(movie) {
                movie.mediaInfo?.jellyfinId?.let {
                    imageUrlService.getItemImageUrl(it, ImageType.LOGO)
                }
            }
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = modifier,
        ) {
            TitleOrLogo(
                title = movie.title,
                logoImageUrl = logoImageUrl,
                showLogo = showLogo,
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
                val resources = LocalResources.current
                val details =
                    remember(movie, rating, resources) {
                        buildList {
                            // The year, as on the movie page
                            movie.releaseDate
                                ?.take(4)
                                ?.takeIf { it.length == 4 }
                                ?.let(::add)
                            movie.runtime
                                ?.toDouble()
                                ?.minutes
                                ?.roundMinutes
                                ?.let { add(resources.formatDuration(it)) }
                            val release =
                                movie.releases
                                    ?.results
                                    ?.firstOrNull { it.iso31661 == Locale.getDefault().country }
                                    ?: movie.releases
                                        ?.results
                                        ?.firstOrNull { it.iso31661 == Locale.US.country }
                                    ?: movie.releases
                                        ?.results
                                        ?.firstOrNull()

                            release
                                ?.releaseDates
                                ?.firstOrNull()
                                ?.certification
                                ?.takeIf { it.isNotNullOrBlank() }
                                ?.let(::add)
                        }.let {
                            listToDotString(
                                it,
                                rating?.audienceRating,
                                rating?.criticRating?.toFloat(),
                            )
                        }
                    }

                QuickDetailsText(details, Modifier.padding(start = HeaderUtils.startPadding))
                movie.genres?.mapNotNull { it.name }?.letNotEmpty {
                    GenreText(it, Modifier.padding(start = HeaderUtils.startPadding))
                }
            }
        }
    }
}
