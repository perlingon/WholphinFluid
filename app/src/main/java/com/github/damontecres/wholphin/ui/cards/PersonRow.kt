package com.github.damontecres.wholphin.ui.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.Person
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.nav.BackdropContrast
import com.github.damontecres.wholphin.ui.rememberInt
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.rowHeadline
import org.jellyfin.sdk.model.api.PersonKind

@Composable
fun PersonRow(
    people: List<Person>,
    onClick: (Person) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes title: Int = R.string.people_title,
    onLongClick: ((Int, Person) -> Unit)? = null,
    // A badge on each card with how many titles in the library the person is in
    showAppearances: Boolean = false,
    // Moves the headline and the first card further right, such as to line up with text above
    extraStart: Dp = 0.dp,
) {
    val firstFocus = remember { FocusRequester() }
    var position by rememberInt()
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.rowHeadline,
            color = BackdropContrast.rowText(),
            modifier = Modifier.padding(start = FluidLayout.headlineInset() + extraStart),
        )
        LazyRow(
            state = rememberLazyListState(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding =
                PaddingValues(
                    // The first card lines up with the headlines; the rest scroll full width
                    start = FluidLayout.rowStart(Spacing.sm) + extraStart,
                    end = Spacing.sm,
                    top = Spacing.sm,
                    bottom = Spacing.sm,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRestorer(firstFocus),
        ) {
            itemsIndexed(people) { index, person ->
                PersonCard(
                    person = person,
                    showAppearances = showAppearances,
                    onClick = {
                        position = index
                        onClick.invoke(person)
                    },
                    onLongClick = {
                        position = index
                        onLongClick?.invoke(index, person)
                    },
                    modifier =
                        Modifier
                            .width(personRowCardWidth)
                            .ifElse(index == position, Modifier.focusRequester(firstFocus))
                            .animateItem(),
                )
            }
        }
    }
}

@Composable
fun DiscoverPersonRow(
    people: List<DiscoverItem>,
    onClick: (DiscoverItem) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes title: Int = R.string.people_title,
    onLongClick: ((Int, DiscoverItem) -> Unit)? = null,
) {
    val firstFocus = remember { FocusRequester() }
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.rowHeadline,
            color = BackdropContrast.rowText(),
            modifier = Modifier.padding(start = FluidLayout.headlineInset()),
        )
        LazyRow(
            state = rememberLazyListState(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding =
                PaddingValues(
                    // The first card lines up with the headlines; the rest scroll full width
                    start = FluidLayout.rowStart(Spacing.sm),
                    end = Spacing.sm,
                    top = Spacing.sm,
                    bottom = Spacing.sm,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRestorer(firstFocus),
        ) {
            itemsIndexed(people) { index, person ->
                PersonCard(
                    name = person.title,
                    role = person.subtitle,
                    imageUrl = person.posterUrl,
                    favorite = false,
                    onClick = { onClick.invoke(person) },
                    onLongClick = { onLongClick?.invoke(index, person) },
                    modifier =
                        Modifier
                            .width(personRowCardWidth)
                            .ifElse(index == 0, Modifier.focusRequester(firstFocus))
                            .animateItem(),
                )
            }
        }
    }
}

val personRowCardWidth = 170.dp

/**
 * Splits a title's people into its cast (actors, guest stars and people without a job) and the people behind the
 * camera. Someone with several jobs behind the camera gets one card, with the jobs joined, such
 * as "Director & Writer"
 */
fun List<Person>.splitCastAndCrew(): Pair<List<Person>, List<Person>> {
    val (cast, crew) = partition { it.type == PersonKind.ACTOR || it.type == PersonKind.GUEST_STAR || it.type == PersonKind.UNKNOWN }
    val mergedCrew =
        crew
            .groupBy { it.id }
            .values
            .map { jobs ->
                jobs.first().copy(
                    role =
                        jobs
                            .mapNotNull { it.role?.takeIf { role -> role.isNotBlank() } }
                            .distinct()
                            .joinToString(" & ")
                            .ifBlank { null },
                )
            }
    return cast to mergedCrew
}
