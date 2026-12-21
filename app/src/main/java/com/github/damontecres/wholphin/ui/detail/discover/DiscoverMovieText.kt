package com.github.damontecres.wholphin.ui.detail.discover

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import com.github.damontecres.wholphin.api.seerr.model.MovieDetails
import com.github.damontecres.wholphin.data.model.DiscoverRating
import com.github.damontecres.wholphin.services.jellyfinId
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.components.LogoLanguage
import com.github.damontecres.wholphin.ui.formatDuration
import com.github.damontecres.wholphin.ui.isNotNullOrBlank
import com.github.damontecres.wholphin.ui.listToDotString
import com.github.damontecres.wholphin.ui.roundMinutes
import org.jellyfin.sdk.model.api.ImageType
import java.util.Locale
import kotlin.time.Duration.Companion.minutes

/**
 * The text about a Discover movie for its front page and slideshow: the title (or the library's
 * logo), "2025 · 2h 14m · PG-13" with the ratings, the genres, the tagline and the plot
 */
@Composable
fun rememberDiscoverMovieText(
    movie: MovieDetails,
    rating: DiscoverRating?,
): DiscoverText {
    val imageUrlService = LocalImageUrlService.current
    val resources = LocalResources.current
    return remember(movie, rating, resources) {
        val details =
            buildList {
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
        DiscoverText(
            title = movie.title,
            logoUrl =
                movie.mediaInfo
                    ?.jellyfinId
                    ?.takeUnless { LogoLanguage.isNonLatinLanguage(movie.originalLanguage) }
                    ?.let { imageUrlService.getItemImageUrl(it, ImageType.LOGO) },
            details = details,
            genres = movie.genres?.mapNotNull { it.name }.orEmpty(),
            tagline = movie.tagline?.takeIf { it.isNotBlank() },
            plot = movie.overview?.takeIf { it.isNotBlank() },
        )
    }
}
