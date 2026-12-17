package com.github.damontecres.wholphin.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus

// The digits and symbols, in place of the letters. Backspace and the search key follow the last row
private val SymbolRows =
    listOf(
        "1234567890",
        "-/:;()&@\"'",
        ",.!?#%+*=_",
    )

// Backspace and the search key, after the last row of letters, are this many keys wide each, and
// so is the mode switch in the bottom row (the space bar fills the rest)
private const val WideKeyWidth = 2

private val KeyHeight = 32.dp
private val KeyGap = Spacing.xs

// A focused key grows a little
private const val FocusedKeyScale = 1.12f

private class KeySpec(
    val width: Int,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
    val content: @Composable () -> Unit,
)

/**
 * An on-screen keyboard inside the search panel, used with the d-pad, on a lighter plate. It fits
 * the panel's width, and its letters follow the app's language (see keyboard.xml). It types
 * straight into the search, so the results update with each key. Focus stays on it: moving past
 * the end of a row comes back in at its other end, and past the top or bottom row at the other.
 * Long press on backspace clears the search
 *
 * @param onType adds the text at the end of the search
 * @param onBackspace removes the last character
 * @param onClear empties the search
 * @param onSearch the search key
 * @param suggestions words offered for the word being typed, in a row above the keys
 * @param onSuggestion puts a suggestion in place of the word being typed
 */
@Composable
fun PanelKeyboard(
    onType: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    suggestions: List<String> = emptyList(),
    onSuggestion: (String) -> Unit = {},
) {
    var symbols by rememberSaveable { mutableStateOf(false) }
    val layout = stringResource(R.string.panel_keyboard_rows)
    val letterRows = remember(layout) { layout.split('|').filter { it.isNotEmpty() } }
    val charRows = if (symbols) SymbolRows else letterRows

    val backspaceLabel = stringResource(R.string.keyboard_backspace)
    val searchLabel = stringResource(R.string.search)
    val spaceLabel = stringResource(R.string.keyboard_space)
    val modeLabel = stringResource(if (symbols) R.string.keyboard_letters_mode else R.string.keyboard_symbols_mode)

    val rows: List<List<KeySpec>> =
        charRows.mapIndexed { index, chars ->
            val keys = chars.map { c -> KeySpec(1, { onType(c.toString()) }) { CharLabel(c) } }
            if (index == charRows.lastIndex) {
                keys +
                    KeySpec(WideKeyWidth, onBackspace, onClear) {
                        Icon(
                            painter = painterResource(R.drawable.ic_backspace),
                            contentDescription = backspaceLabel,
                            modifier = Modifier.size(16.dp),
                        )
                    } +
                    KeySpec(WideKeyWidth, onSearch) { TextLabel(searchLabel) }
            } else {
                keys
            }
        }
    // Every key is the same width, set by the widest row, so the keyboard fills the panel's width
    val columns = maxOf(rows.maxOf { row -> row.sumOf { it.width } }, WideKeyWidth + 2)
    val allRows =
        rows +
            listOf(
                listOf(
                    KeySpec(WideKeyWidth, { symbols = !symbols }) { TextLabel(modeLabel) },
                    KeySpec(columns - WideKeyWidth, { onType(" ") }) { TextLabel(spaceLabel) },
                ),
            )
    // The first and last key of each row, for moving round from one end to the other
    val firstKeys = remember(allRows.size) { List(allRows.size) { FocusRequester() } }
    val lastKeys = remember(allRows.size) { List(allRows.size) { FocusRequester() } }
    // Every key of the top row, and the one last focused there: down from the suggestions, and
    // after picking one, focus goes back to it
    val topKeys = remember(allRows.first().size) { List(allRows.first().size) { FocusRequester() } }
    var lastTopKey by remember { mutableIntStateOf(0) }
    val backToTopRow = { (topKeys.getOrNull(lastTopKey) ?: topKeys.first()).tryRequestFocus() }

    Column(
        verticalArrangement = Arrangement.spacedBy(KeyGap),
        modifier =
            modifier
                .fillMaxWidth()
                .background(KeyboardPlateColor, RoundedCornerShape(10.dp))
                .padding(Spacing.sm)
                .focusProperties {
                    // Focus stays on the keyboard: past the top or bottom row, it comes back in at
                    // the other
                    onExit = {
                        when (requestedFocusDirection) {
                            FocusDirection.Up -> {
                                cancelFocusChange()
                                firstKeys.last().tryRequestFocus()
                            }

                            FocusDirection.Down -> {
                                cancelFocusChange()
                                firstKeys.first().tryRequestFocus()
                            }

                            FocusDirection.Left, FocusDirection.Right -> {
                                cancelFocusChange()
                            }

                            else -> {}
                        }
                    }
                }.focusGroup(),
    ) {
        // The row keeps its place while empty, so the keys don't move as suggestions come and go
        if (suggestions.isEmpty()) {
            Spacer(Modifier.height(KeyHeight + Spacing.xs - KeyGap))
        } else {
            SuggestionRow(
                suggestions = suggestions,
                onClick = {
                    onSuggestion(it)
                    backToTopRow()
                },
                down = topKeys.getOrNull(lastTopKey) ?: topKeys.first(),
            )
        }
        allRows.forEachIndexed { rowIndex, keys ->
            val missing = columns - keys.sumOf { it.width }
            Row(
                horizontalArrangement = Arrangement.spacedBy(KeyGap),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // A row with fewer keys than the widest is centred
                if (missing > 0) Spacer(Modifier.weight(missing / 2f))
                keys.forEachIndexed { keyIndex, key ->
                    val first = keyIndex == 0
                    val last = keyIndex == keys.lastIndex
                    KeySurface(
                        onClick = key.onClick,
                        onLongClick = key.onLongClick,
                        modifier =
                            Modifier
                                .weight(key.width.toFloat())
                                .then(if (first) Modifier.focusRequester(firstKeys[rowIndex]) else Modifier)
                                .then(if (last) Modifier.focusRequester(lastKeys[rowIndex]) else Modifier)
                                .then(
                                    if (rowIndex == 0) {
                                        Modifier
                                            .focusRequester(topKeys[keyIndex])
                                            .onFocusChanged { if (it.isFocused) lastTopKey = keyIndex }
                                    } else {
                                        Modifier
                                    },
                                ).focusProperties {
                                    // Past the end of a row, round to its other end
                                    if (first) left = lastKeys[rowIndex]
                                    if (last) right = firstKeys[rowIndex]
                                },
                    ) {
                        key.content()
                    }
                }
                if (missing > 0) Spacer(Modifier.weight(missing / 2f))
            }
        }
    }
}

/** The suggestions above the keys, as small pills; down goes back to [down] */
@Composable
private fun SuggestionRow(
    suggestions: List<String>,
    onClick: (String) -> Unit,
    down: FocusRequester,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(KeyGap),
        contentPadding = PaddingValues(horizontal = Spacing.xs),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.xs),
    ) {
        items(suggestions, key = { it }) { word ->
            Surface(
                onClick = { onClick(word) },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                colors =
                    ClickableSurfaceDefaults.colors(
                        containerColor = Color.White.copy(alpha = .12f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                        focusedContentColor = MaterialTheme.colorScheme.surface,
                    ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = FocusedKeyScale),
                modifier =
                    Modifier
                        .height(KeyHeight)
                        .focusProperties { this.down = down },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.sm),
                ) {
                    TextLabel(word)
                }
            }
        }
    }
}

@Composable
private fun CharLabel(c: Char) {
    Text(
        text = c.toString(),
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
private fun TextLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun KeySurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    // The same look as the panel's other buttons; the focused key grows a little (animated)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = .12f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                focusedContentColor = MaterialTheme.colorScheme.surface,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = FocusedKeyScale),
        modifier = modifier.height(KeyHeight),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            content()
        }
    }
}

// The plate under the keys, a little lighter than the panel
private val KeyboardPlateColor = Color.White.copy(alpha = .06f)
