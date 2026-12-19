package com.github.damontecres.wholphin.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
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
    // As a focused navigation button (NavButtonRow), with a symbol before the text
    val color = MaterialTheme.colorScheme.surface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier =
            modifier
                .shadow(BadgeShadow, CircleShape)
                .background(MaterialTheme.colorScheme.onSurface, CircleShape)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm + Spacing.xs),
    ) {
        NoteIcons[res]?.let { icon ->
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(NoteIconSize),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Normal,
            color = color,
        )
    }
}

/** The symbol shown before each editorial note (Material Symbols Rounded, filled) */
private val NoteIcons =
    mapOf(
        R.string.current_note_new_movie to R.drawable.ic_note_new_releases,
        R.string.current_note_new_release to R.drawable.ic_note_new_releases,
        R.string.current_note_new_in_library to R.drawable.ic_note_celebration,
        R.string.current_note_new_series to R.drawable.ic_note_new_releases,
        R.string.current_note_whole_series to R.drawable.ic_note_celebration,
        R.string.current_note_sequel to R.drawable.ic_note_star_shine,
        R.string.current_note_hidden_gem to R.drawable.ic_note_auto_awesome,
        R.string.current_note_anniversary to R.drawable.ic_note_featured_seasonal_and_gifts,
        R.string.current_note_critics to R.drawable.ic_note_military_tech,
        R.string.current_note_audience to R.drawable.ic_note_thumb_up,
        R.string.current_note_daily_pick to R.drawable.ic_note_lightbulb,
        R.string.current_note_watchlist to R.drawable.ic_note_bookmark,
    )

private val NoteIconSize = 20.dp

// A small shadow under the badge
private val BadgeShadow = 4.dp
