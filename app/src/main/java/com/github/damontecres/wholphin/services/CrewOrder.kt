package com.github.damontecres.wholphin.services

import org.jellyfin.sdk.model.api.PersonKind

// The jobs shown in the "Behind the camera" rows, in this order: directors, writers, director of
// photography, producers, editors, composers, production and costume design, then effects (see
// EFFECTS_RANK). Other jobs are left out to keep the row short
private val crewJobRanks =
    mapOf(
        "Director" to 0,
        "Co-Director" to 0,
        "Screenplay" to 1,
        "Writer" to 1,
        "Teleplay" to 1,
        "Story" to 1,
        "Novel" to 1,
        "Book" to 1,
        "Author" to 1,
        "Creator" to 1,
        "Director of Photography" to 2,
        "Producer" to 3,
        "Editor" to 4,
        "Original Music Composer" to 5,
        "Music" to 5,
        "Composer" to 5,
        "Production Design" to 6,
        "Costume Design" to 7,
    )

// Any job with special or visual effects in its name, such as "Visual Effects Supervisor", last
private const val EFFECTS_RANK = 8

// How many people each of those groups shows at most (tuning values)
private val crewMaxPerRank = mapOf(0 to 3, 1 to 3, 2 to 2, 3 to 3, 4 to 2, 5 to 2, 6 to 1, 7 to 1, EFFECTS_RANK to 3)

/** Where a job (TMDB's English job name) goes in the "Behind the camera" row, null when left out */
fun crewJobRank(job: String?): Int? =
    job?.trim()?.let {
        crewJobRanks[it]
            ?: EFFECTS_RANK.takeIf { _ ->
                it.contains("Visual Effects", ignoreCase = true) || it.contains("Special Effects", ignoreCase = true)
            }
    }

/**
 * The same for a library person: by the job the server gave, or by the kind of person when the server gave
 * no job
 */
fun crewJobRank(
    job: String?,
    kind: PersonKind,
): Int? =
    if (job.isNullOrBlank()) {
        when (kind) {
            PersonKind.DIRECTOR -> 0
            PersonKind.WRITER, PersonKind.CREATOR, PersonKind.AUTHOR -> 1
            PersonKind.PRODUCER -> 3
            PersonKind.EDITOR -> 4
            PersonKind.COMPOSER -> 5
            else -> null
        }
    } else {
        crewJobRank(job)
    }

/**
 * Orders the people behind the camera: one entry per person with their jobs joined, such as
 * "Director & Writer", directors first, then writers, the director of photography, producers,
 * editors, composers, production and costume design and special or visual effects, a few of each.
 * A person is placed by their first job in that order; jobs outside it are left out
 */
fun <T> List<T>.orderCrew(
    personId: (T) -> Any?,
    rank: (T) -> Int?,
    job: (T) -> String?,
    withJobs: (T, String?) -> T,
): List<T> =
    mapNotNull { entry -> rank(entry)?.let { entry to it } }
        .groupBy { personId(it.first) }
        .values
        .map { jobs ->
            val sorted = jobs.sortedBy { it.second }
            val person =
                withJobs(
                    sorted.first().first,
                    sorted
                        .mapNotNull { job(it.first)?.takeIf { text -> text.isNotBlank() } }
                        .distinct()
                        .joinToString(" & ")
                        .ifBlank { null },
                )
            sorted.first().second to person
        }.groupBy({ it.first }, { it.second })
        .toSortedMap()
        .flatMap { (rank, people) -> people.take(crewMaxPerRank[rank] ?: 0) }
