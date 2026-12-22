package com.github.damontecres.wholphin.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.ui.FontAwesome
import com.github.damontecres.wholphin.ui.theme.Spacing

/**
 * The small text badge in a card's corner: the reason it is in a row (e.g. "New episode"), the
 * episode number, the number of unseen episodes. One style for all of them, set here
 */
@Composable
fun CardBadge(
    text: String,
    modifier: Modifier = Modifier,
    /** Optional Font Awesome glyph shown before the text */
    icon: String? = null,
) {
    Text(
        text =
            buildAnnotatedString {
                if (icon != null) {
                    withStyle(SpanStyle(fontFamily = FontAwesome, fontWeight = FontWeight.Normal)) {
                        append(icon)
                    }
                    append("\u2002")
                }
                append(text)
            },
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = Color.White,
        modifier =
            modifier
                .background(Color.Black.copy(alpha = CARD_BADGE_ALPHA), RoundedCornerShape(25))
                .padding(Spacing.xs),
    )
}

// The black background, a little see-through
// The black background of card badges, also used by the Discover availability marks
const val CARD_BADGE_ALPHA = 0.85f
