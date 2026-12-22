package com.github.damontecres.wholphin.services

import org.jellyfin.sdk.model.api.PersonKind
import org.junit.Assert.assertEquals
import org.junit.Test

class CrewOrderTest {
    private data class Job(
        val id: Int,
        val job: String?,
        val kind: PersonKind = PersonKind.UNKNOWN,
    )

    private fun List<Job>.ordered() =
        orderCrew(
            personId = { it.id },
            rank = { crewJobRank(it.job, it.kind) },
            job = { it.job },
            withJobs = { entry, jobs -> entry.copy(job = jobs) },
        )

    @Test
    fun directorFirstThenWriterThenPhotography() {
        val result =
            listOf(
                Job(1, "Producer"),
                Job(2, "Director of Photography"),
                Job(3, "Screenplay"),
                Job(4, "Director"),
            ).ordered()
        assertEquals(listOf(4, 3, 2, 1), result.map { it.id })
    }

    @Test
    fun jobsOfOnePersonAreJoinedAndOtherJobsLeftOut() {
        val result =
            listOf(
                Job(1, "Screenplay"),
                Job(1, "Director"),
                Job(2, "Executive Producer"),
                Job(3, "Visual Effects Supervisor"),
            ).ordered()
        assertEquals(listOf(Job(1, "Director & Screenplay"), Job(3, "Visual Effects Supervisor")), result)
    }

    @Test
    fun kindIsUsedWhenNoJobAndGroupsAreLimited() {
        val result =
            (1..5).map { Job(it, null, PersonKind.DIRECTOR) } + Job(9, null, PersonKind.CONDUCTOR)
        assertEquals(listOf(1, 2, 3), result.ordered().map { it.id })
    }
}
