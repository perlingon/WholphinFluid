package com.github.damontecres.wholphin.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import androidx.tv.material3.surfaceColorAtElevation
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.detail.PersonPhoto
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import kotlinx.coroutines.delay

/**
 * The search panel's heading over the results, as big as a library's genre page title: each word
 * of the search on its own. A person named in the search ([people]) is one word, with the
 * person's photo, and so is a tag or genre of several words ([phrases]). Words that found movies or shows by a tag or genre ([labelWords], lower case)
 * look like a tag; other words are in quotes. Required words ([required]) have an outline and bold
 * text. OK on a word opens a menu: remove it, or make it required (or optional again)
 */
@Composable
fun SearchWordsHeading(
    query: String,
    people: Map<String, SearchPerson>,
    phrases: Set<String>,
    labelWords: Set<String>,
    required: Set<String>,
    optional: Set<String>,
    onQueryChange: (String) -> Unit,
    onToggleRequired: (key: String, neededByOperators: Boolean) -> Unit,
    onDropOperators: (query: String, required: Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    showCaret: Boolean = false,
) {
    val parsed = remember(query, people, phrases) { searchQuery(query, people.keys, phrases) }
    val tokens = parsed.tokens
    // With "och"/"eller", a word that isn't in an "eller" group is needed and looks required
    val neededByOperators =
        remember(parsed) {
            if (parsed.hasOperators) parsed.groups.filter { it.size == 1 }.mapTo(HashSet()) { it.first().key } else emptySet()
        }
    val requesters = remember(tokens.size) { List(tokens.size) { FocusRequester() } }
    // After removing a word, the place to focus once the words have updated
    var focusAfterRemove by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(tokens) {
        val index = focusAfterRemove ?: return@LaunchedEffect
        focusAfterRemove = null
        withFrameNanos { }
        requesters.getOrNull(index.coerceAtMost(requesters.size - 1))?.tryRequestFocus()
    }
    // The word whose menu is open
    var menuFor by remember { mutableStateOf<Int?>(null) }
    // The word to focus again once its menu has closed
    var refocus by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(refocus) {
        val index = refocus ?: return@LaunchedEffect
        refocus = null
        withFrameNanos { }
        requesters.getOrNull(index)?.tryRequestFocus()
    }
    // The word still being typed: the last one, while the keyboard types and no space follows it.
    // The caret goes inside it, right after the last letter, and a plain word has no closing quote yet
    val typingLast =
        showCaret && query.isNotEmpty() && !query.last().isWhitespace() && parsed.parts.lastOrNull() is SearchPart.Word
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(start = Spacing.md, bottom = Spacing.md),
    ) {
        parsed.parts.forEachIndexed { partIndex, part ->
            if (part is SearchPart.Operator) {
                // An "och" the search implies ("Examplesson på 90-talet") isn't shown
                if (part.text.isEmpty()) return@forEachIndexed
                // "och" and "eller" between the words, so the search's grouping shows
                Text(
                    text = part.text.lowercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f),
                )
                return@forEachIndexed
            }
            val token = (part as SearchPart.Word).token
            val index = tokens.indexOfFirst { it.key == token.key }
            val person = if (token.isPerson) people[token.key] else null
            val byOperators = token.key in neededByOperators
            val isRequired = token.key in required || (byOperators && token.key !in optional)
            var height by remember { mutableIntStateOf(0) }
            Box {
                SearchWord(
                    text = releaseYears(token.text)?.let { releasedText(it) } ?: token.text,
                    person = person,
                    // "filmer", "serier": the kind of titles, shown like a tag
                    tag = token.key in labelWords || (part == parsed.parts.firstOrNull() && searchTypeOf(token.text) != null),
                    required = isRequired,
                    typing = typingLast && partIndex == parsed.parts.lastIndex,
                    onClick = { menuFor = index },
                    modifier =
                        Modifier
                            .focusRequester(requesters[index])
                            .onSizeChanged { height = it.height },
                )
                if (menuFor == index) {
                    SearchWordMenu(
                        offsetY = height,
                        person = person != null,
                        required = isRequired,
                        onRemove = {
                            menuFor = null
                            focusAfterRemove = index
                            onQueryChange(parsed.without(index))
                        },
                        onToggleRequired = {
                            menuFor = null
                            refocus = index
                            if (parsed.hasOperators) {
                                // Changed by hand: "och"/"eller" go, so only Måste decides what is needed
                                val shownRequired =
                                    tokens
                                        .filter { it.key in required || (it.key in neededByOperators && it.key !in optional) }
                                        .mapTo(HashSet()) { it.key }
                                val now = if (isRequired) shownRequired - token.key else shownRequired + token.key
                                onDropOperators(parsed.withoutOperators(), now)
                            } else {
                                onToggleRequired(token.key, byOperators)
                            }
                        },
                        onDismiss = {
                            menuFor = null
                            refocus = index
                        },
                    )
                }
            }
        }
        // Where the keyboard types, while it has focus
        if (showCaret && !typingLast) TypingCaret()
    }
}

/** A blinking bar after the last word, as tall as the words' text */
@Composable
internal fun TypingCaret(modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(CaretBlinkMillis)
            visible = !visible
        }
    }
    val lineHeight = MaterialTheme.typography.headlineSmall.lineHeight
    val height = with(LocalDensity.current) { lineHeight.toDp() }
    Box(
        modifier
            .size(width = CaretWidth, height = height)
            .alpha(if (visible) 1f else 0f)
            .background(MaterialTheme.colorScheme.onBackground),
    )
}

private const val CaretBlinkMillis = 530L
private val CaretWidth = 2.dp

/** One word of the heading: a tag, a person with their photo, or a plain word in quotes */
@Composable
private fun SearchWord(
    text: String,
    person: SearchPerson?,
    tag: Boolean,
    required: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    typing: Boolean = false,
) {
    val pill = tag || person != null || required
    val outline = MaterialTheme.colorScheme.onBackground
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (tag || person != null) Color.White.copy(alpha = .12f) else Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                focusedContentColor = MaterialTheme.colorScheme.surface,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = if (required) Border(BorderStroke(2.dp, outline), shape = RoundedCornerShape(50)) else Border.None,
                focusedBorder =
                    if (required) {
                        Border(BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface), shape = RoundedCornerShape(50))
                    } else {
                        Border.None
                    },
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            // Every word the same height, people with their photo too, the text in the middle
            modifier =
                Modifier
                    .height(WordHeight)
                    .padding(
                        start =
                            if (person != null) {
                                Spacing.xs + Spacing.xs
                            } else if (pill) {
                                Spacing.lg
                            } else {
                                Spacing.xs
                            },
                        end = if (pill) Spacing.lg else Spacing.xs,
                    ),
        ) {
            if (person != null) {
                PersonPhoto(
                    imageUrl = person.imageUrl,
                    name = person.name,
                    shape = CircleShape,
                    fontSize = 14.sp,
                    modifier = Modifier.size(40.dp).clip(CircleShape),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    // A plain word gets its closing quote once it is finished
                    text =
                        when {
                            tag || person != null -> text
                            typing -> "'$text"
                            else -> "'$text'"
                        },
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = if (required) FontWeight.Bold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (typing) TypingCaret()
            }
        }
    }
}

// The height of every word in the heading: room for a person's photo, and for a tag's text with
// some space above and below
private val WordHeight = 56.dp

/** The menu under a word: remove it, or make it required (or optional again) */
@Composable
private fun SearchWordMenu(
    offsetY: Int,
    person: Boolean,
    required: Boolean,
    onRemove: () -> Unit,
    onToggleRequired: () -> Unit,
    onDismiss: () -> Unit,
) {
    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(0, offsetY),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            first.tryRequestFocus()
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            colors =
                SurfaceDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(4.dp),
                ),
            modifier = Modifier.padding(top = Spacing.sm).width(280.dp),
        ) {
            Column(modifier = Modifier.padding(6.dp)) {
                SearchWordMenuItem(
                    title = stringResource(R.string.search_word_remove),
                    hint = null,
                    onClick = onRemove,
                    modifier = Modifier.focusRequester(first),
                )
                SearchWordMenuItem(
                    title = stringResource(if (required) R.string.search_word_make_optional else R.string.search_word_require),
                    hint =
                        if (required) {
                            null
                        } else {
                            stringResource(if (person) R.string.search_person_require_hint else R.string.search_word_require_hint)
                        },
                    onClick = onToggleRequired,
                )
            }
        }
    }
}

@Composable
private fun SearchWordMenuItem(
    title: String,
    hint: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                focusedContentColor = MaterialTheme.colorScheme.surface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (hint != null) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * Shown under the heading when no movie or show matches: with required words, a button to make
 * them all optional ([onMakeAllOptional]) and New search, which clears it; without, only the latter.
 * The buttons don't take focus by themselves
 */
@Composable
fun SearchNoMatches(
    message: String,
    onMakeAllOptional: (() -> Unit)?,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(start = FluidLayout.headlineInset(), bottom = Spacing.md)) {
        Text(
            text = message,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.padding(top = Spacing.md),
        ) {
            if (onMakeAllOptional != null) {
                SearchNoMatchesButton(stringResource(R.string.search_make_all_optional), onMakeAllOptional)
            }
            SearchNoMatchesButton(stringResource(R.string.search_new), onClear)
        }
    }
}

@Composable
private fun SearchNoMatchesButton(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = .14f),
                contentColor = MaterialTheme.colorScheme.onBackground,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                focusedContentColor = MaterialTheme.colorScheme.surface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        )
    }
}

/** How release years read in the heading: "released in the 1990s", "released in 1994" */
@Composable
private fun releasedText(years: IntRange): String =
    when {
        years.first == years.last -> stringResource(R.string.search_released_year, years.first)
        years.first % 10 == 0 && years.last == years.first + 9 -> stringResource(R.string.search_released_decade, years.first)
        else -> stringResource(R.string.search_released_span, years.first, years.last)
    }
