package com.github.damontecres.wholphin.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.theme.Spacing
import java.util.UUID

/**
 * A focused card whose note is shown in the screen's top right corner instead of on the card
 * (where the clock is, which is hidden meanwhile)
 */
object ScreenCornerNote {
    /** The focused card on the home page */
    val item = mutableStateOf<BaseItem?>(null)

    /** The card last opened from the home page; its detail page keeps the note */
    val opened = mutableStateOf<BaseItem?>(null)

    /** Shown by the open detail page */
    val detail = mutableStateOf<BaseItem?>(null)
}

/** On a detail page: keeps the note of the card it was opened from in the corner */
@Composable
fun KeepScreenCornerNote(itemId: UUID) {
    val opened = ScreenCornerNote.opened.value?.takeIf { it.id == itemId && it.cardNoteInCorner }
    DisposableEffect(opened) {
        ScreenCornerNote.detail.value = opened
        onDispose {
            if (ScreenCornerNote.detail.value === opened) ScreenCornerNote.detail.value = null
        }
    }
}

/** The note of [item] as a larger badge: on the accent colour if it says something is new, else white on black */
@Composable
fun ScreenCornerNoteBadge(
    item: BaseItem,
    modifier: Modifier = Modifier,
) {
    val res = item.cardNote ?: return
    val arg = item.cardNoteArg
    val text = arg?.let { stringResource(res, it) } ?: stringResource(res)
    val accent = MaterialTheme.colorScheme.primary
    val isNew = item.cardNoteAccent
    val textColor =
        remember(accent, isNew) {
            if (!isNew || ColorUtils.calculateContrast(Color.White.toArgb(), accent.toArgb()) >= MIN_WHITE_CONTRAST) {
                Color.White
            } else {
                Color.Black
            }
        }
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Medium,
        color = textColor,
        modifier =
            modifier
                .then(if (isNew) Modifier.shadow(2.dp, RoundedCornerShape(25)) else Modifier)
                .background(
                    (if (isNew) accent else Color.Black).copy(alpha = BACKGROUND_ALPHA),
                    shape = RoundedCornerShape(25),
                ).padding(horizontal = Spacing.md, vertical = Spacing.sm),
    )
}

private const val MIN_WHITE_CONTRAST = 3.0

// A little see-through (tuning value)
private const val BACKGROUND_ALPHA = 0.8f
