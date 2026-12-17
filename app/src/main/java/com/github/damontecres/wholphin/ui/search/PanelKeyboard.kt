package com.github.damontecres.wholphin.ui.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

// The digits and symbols, in place of the letters. Comma, full stop and backspace follow the last row
private val SymbolRows =
    listOf(
        "1234567890",
        "-/:;()&@\"'",
        "!?#%+*=_",
    )

// After the last row of letters (or symbols)
private const val LastRowExtras = ",."

// The bottom row: the mode switch and the search key are this many keys wide; the space bar fills
// the rest
private const val WideKeyWidth = 2

private val KeyHeight = 32.dp
private val KeyGap = Spacing.xs

/**
 * An on-screen keyboard inside the search panel, used with the d-pad. It fits the panel's width,
 * and its letters follow the app's language (see keyboard.xml). It types straight into the search,
 * so the results update with each key. Long press on backspace clears the search
 *
 * @param onType adds the text at the end of the search
 * @param onBackspace removes the last character
 * @param onClear empties the search
 * @param onSearch the search key
 */
@Composable
fun PanelKeyboard(
    onType: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var symbols by rememberSaveable { mutableStateOf(false) }
    val layout = stringResource(R.string.panel_keyboard_rows)
    val letterRows = remember(layout) { layout.split('|').filter { it.isNotEmpty() } }
    val rows = if (symbols) SymbolRows else letterRows
    // Every key is the same width, set by the longest row, so the keyboard fills the panel's width
    val columns =
        remember(rows) {
            maxOf(
                rows.maxOf { it.length },
                rows.last().length + LastRowExtras.length + 1,
                WideKeyWidth * 2 + 2,
            )
        }

    Column(
        verticalArrangement = Arrangement.spacedBy(KeyGap),
        modifier = modifier.fillMaxWidth().focusGroup(),
    ) {
        rows.forEachIndexed { index, keys ->
            val last = index == rows.lastIndex
            val keyCount = keys.length + if (last) LastRowExtras.length + 1 else 0
            KeyRow(columns - keyCount) {
                keys.forEach { CharacterKey(it, onType) }
                if (last) {
                    LastRowExtras.forEach { CharacterKey(it, onType) }
                    KeySurface(
                        onClick = onBackspace,
                        onLongClick = onClear,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_backspace),
                            contentDescription = stringResource(R.string.keyboard_backspace),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        KeyRow(0) {
            LabelKey(
                text =
                    stringResource(
                        if (symbols) R.string.keyboard_letters_mode else R.string.keyboard_symbols_mode,
                    ),
                onClick = { symbols = !symbols },
                modifier = Modifier.weight(WideKeyWidth.toFloat()),
            )
            LabelKey(
                text = stringResource(R.string.keyboard_space),
                onClick = { onType(" ") },
                modifier = Modifier.weight((columns - WideKeyWidth * 2).toFloat()),
            )
            LabelKey(
                text = stringResource(R.string.search),
                onClick = onSearch,
                modifier = Modifier.weight(WideKeyWidth.toFloat()),
            )
        }
    }
}

/**
 * A row of keys; a row with fewer keys than the widest is centred
 */
@Composable
private fun KeyRow(
    missingKeys: Int,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(KeyGap),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (missingKeys > 0) Spacer(Modifier.weight(missingKeys / 2f))
        content()
        if (missingKeys > 0) Spacer(Modifier.weight(missingKeys / 2f))
    }
}

@Composable
private fun RowScope.CharacterKey(
    key: Char,
    onType: (String) -> Unit,
) = KeySurface(
    onClick = { onType(key.toString()) },
    modifier = Modifier.weight(1f),
) {
    Text(
        text = key.toString(),
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
private fun LabelKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = KeySurface(
    onClick = onClick,
    modifier = modifier,
) {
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
    // The same look as the panel's other buttons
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
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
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
