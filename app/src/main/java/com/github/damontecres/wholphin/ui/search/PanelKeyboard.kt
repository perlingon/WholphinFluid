package com.github.damontecres.wholphin.ui.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.theme.Spacing

// Keys in each row
private const val KeysPerRow = 8

// After the language's letters
private const val Punctuation = "-'&"
private const val Digits = "12345678"

// The last row also has the space bar and backspace
private const val LastRowKeys = "90"
private val KeyHeight = 36.dp

/**
 * An on-screen keyboard inside the search panel, used with the d-pad. It types straight into the
 * search, so the results update with each key. Long press on backspace clears the search
 *
 * @param onType adds the text at the end of the search
 * @param onBackspace removes the last character
 * @param onClear empties the search
 */
@Composable
fun PanelKeyboard(
    onType: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = modifier.focusGroup(),
    ) {
        // The letters of the app's language (see keyboard.xml), so the rows follow its alphabet
        val letters = stringResource(R.string.panel_keyboard_letters)
        val rows =
            remember(letters) {
                (letters + Punctuation).chunked(KeysPerRow) + Digits
            }
        rows.forEach { keys ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.fillMaxWidth(),
            ) {
                keys.forEach { key ->
                    CharacterKey(key, onType, Modifier.weight(1f))
                }
                // A short last row of letters keeps its keys the same width as the others
                repeat(KeysPerRow - keys.length) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            LastRowKeys.forEach { key ->
                CharacterKey(key, onType, Modifier.weight(1f))
            }
            KeySurface(
                onClick = { onType(" ") },
                // The space bar is as wide as four keys
                modifier = Modifier.weight(4f),
            ) {
                Text(
                    text = stringResource(R.string.keyboard_space),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            KeySurface(
                onClick = onBackspace,
                onLongClick = onClear,
                modifier = Modifier.weight(2f),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_backspace),
                    contentDescription = stringResource(R.string.keyboard_backspace),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun CharacterKey(
    key: Char,
    onType: (String) -> Unit,
    modifier: Modifier = Modifier,
) = KeySurface(
    onClick = { onType(key.toString()) },
    modifier = modifier,
) {
    Text(
        text = key.toString(),
        style = MaterialTheme.typography.titleMedium,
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
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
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
