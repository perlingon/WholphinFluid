package com.github.damontecres.wholphin.ui.detail

import androidx.annotation.StringRes
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.SeerrItemType

/**
 * The heading of a Discover row on a person's page, such as "Discover more movies directed by
 * %1$s": by the row's department (TMDB's name) and whether it holds movies, series or both
 */
@StringRes
fun personDiscoverTitle(
    department: String,
    items: List<DiscoverItem>,
): Int {
    val movies = items.any { it.type == SeerrItemType.MOVIE }
    val series = items.any { it.type == SeerrItemType.TV }
    // Movies, series, or both
    val kind =
        when {
            movies && !series -> 0
            series && !movies -> 1
            else -> 2
        }
    val titles =
        when (department) {
            "Acting" -> {
                listOf(
                    R.string.discover_person_movies_acting,
                    R.string.discover_person_series_acting,
                    R.string.discover_person_mixed_acting,
                )
            }

            "Directing" -> {
                listOf(
                    R.string.discover_person_movies_directing,
                    R.string.discover_person_series_directing,
                    R.string.discover_person_mixed_directing,
                )
            }

            "Writing" -> {
                listOf(
                    R.string.discover_person_movies_writing,
                    R.string.discover_person_series_writing,
                    R.string.discover_person_mixed_writing,
                )
            }

            "Camera" -> {
                listOf(
                    R.string.discover_person_movies_camera,
                    R.string.discover_person_series_camera,
                    R.string.discover_person_mixed_camera,
                )
            }

            "Sound" -> {
                listOf(
                    R.string.discover_person_movies_sound,
                    R.string.discover_person_series_sound,
                    R.string.discover_person_mixed_sound,
                )
            }

            "Production" -> {
                listOf(
                    R.string.discover_person_movies_production,
                    R.string.discover_person_series_production,
                    R.string.discover_person_mixed_production,
                )
            }

            "Editing" -> {
                listOf(
                    R.string.discover_person_movies_editing,
                    R.string.discover_person_series_editing,
                    R.string.discover_person_mixed_editing,
                )
            }

            else -> {
                return R.string.discover_person_other
            }
        }
    return titles[kind]
}
