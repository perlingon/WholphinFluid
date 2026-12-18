package com.github.damontecres.wholphin.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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

/**
 * The editorial badge: the note of [item], looking like the selected (not focused) button of the
 * home page's navigation
 */
@Composable
fun ScreenCornerNoteBadge(
    item: BaseItem,
    modifier: Modifier = Modifier,
) {
    val res = item.cardNote ?: return
    val arg = item.cardNoteArg
    val text = arg?.let { stringResource(res, it) } ?: stringResource(res)
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .background(Color.White.copy(alpha = SELECTED_ALPHA), CircleShape)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm + Spacing.xs),
    )
}

// As the selected navigation button (NavButtonRow)
private const val SELECTED_ALPHA = .24f
