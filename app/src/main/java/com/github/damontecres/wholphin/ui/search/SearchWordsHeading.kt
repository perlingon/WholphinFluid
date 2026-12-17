package com.github.damontecres.wholphin.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus

/**
 * The search panel's heading over the results, as big as a library's genre page title: each word
 * of the search on its own, then the number of results. Words that found movies or shows by a tag
 * or genre ([labelWords], lower case) look like a tag. OK on a word removes it from the search;
 * focus then moves to the word beside it
 */
@Composable
fun SearchWordsHeading(
    query: String,
    count: Int,
    labelWords: Set<String>,
    onRemoveWord: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val words = remember(query) { query.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() } }
    val requesters = remember(words.size) { List(words.size) { FocusRequester() } }
    // After removing a word, the place to focus once the words have updated
    var focusAfterRemove by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(words) {
        val index = focusAfterRemove ?: return@LaunchedEffect
        focusAfterRemove = null
        withFrameNanos { }
        requesters.getOrNull(index.coerceAtMost(requesters.size - 1))?.tryRequestFocus()
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(start = Spacing.md, bottom = Spacing.md),
    ) {
        words.forEachIndexed { index, word ->
            val tag = word.lowercase() in labelWords
            Surface(
                onClick = {
                    focusAfterRemove = index
                    onRemoveWord(words.filterIndexed { i, _ -> i != index }.joinToString(" "))
                },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                colors =
                    ClickableSurfaceDefaults.colors(
                        containerColor = if (tag) Color.White.copy(alpha = .12f) else Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                        focusedContentColor = MaterialTheme.colorScheme.surface,
                    ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                modifier = Modifier.focusRequester(requesters[index]),
            ) {
                Text(
                    text = word,
                    style = MaterialTheme.typography.displaySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = if (tag) Spacing.md else Spacing.xs),
                )
            }
        }
        Text(
            text = pluralStringResource(R.plurals.search_results_count, count, count),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}
