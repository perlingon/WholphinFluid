package com.github.damontecres.wholphin.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.core.graphics.ColorUtils
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.ui.theme.Spacing

/**
 * A focused card whose note is shown in the screen's top right corner instead of on the card
 * (where the clock is, which is hidden meanwhile)
 */
object ScreenCornerNote {
    val item = mutableStateOf<BaseItem?>(null)
}

/** The note of [item] as a larger badge on the accent colour */
@Composable
fun ScreenCornerNoteBadge(
    item: BaseItem,
    modifier: Modifier = Modifier,
) {
    val res = item.cardNote ?: return
    val arg = item.cardNoteArg
    val text = arg?.let { stringResource(res, it) } ?: stringResource(res)
    val accent = MaterialTheme.colorScheme.primary
    val textColor =
        remember(accent) {
            if (ColorUtils.calculateContrast(Color.White.toArgb(), accent.toArgb()) >= MIN_WHITE_CONTRAST) Color.White else Color.Black
        }
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = textColor,
        modifier =
            modifier
                .background(accent, shape = RoundedCornerShape(25))
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    )
}

private const val MIN_WHITE_CONTRAST = 3.0
