package com.github.damontecres.wholphin.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
 * The editorial badge: the note of [item] in the style of the Media Insights cards on detail pages,
 * with their corners, its text the size of the home page's navigation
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
        color = Color.White,
        modifier =
            modifier
                .background(BadgeBackground, RoundedCornerShape(CORNER))
                // The white outline sits a little inside the edge, the background showing around it
                .padding(OUTLINE_INSET)
                .border(1.dp, Color.White.copy(alpha = OUTLINE_ALPHA), RoundedCornerShape(CORNER - OUTLINE_INSET))
                .padding(horizontal = Spacing.lg - OUTLINE_INSET, vertical = Spacing.sm + Spacing.xs - OUTLINE_INSET),
    )
}

// As the Media Insights cards on detail pages
private val BadgeBackground = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .48f), Color.Black.copy(alpha = .36f)))

// Corners as the Media Insights cards
private val CORNER = 8.dp

// White outline, half see-through, this far inside the edge (tuning values)
private const val OUTLINE_ALPHA = 0.5f
private val OUTLINE_INSET = 3.dp
