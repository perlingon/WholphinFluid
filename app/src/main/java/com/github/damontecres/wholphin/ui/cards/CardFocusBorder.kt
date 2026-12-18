package com.github.damontecres.wholphin.ui.cards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.CardBorder
import androidx.tv.material3.CardDefaults

/** A focused card's outline: white, not the accent colour */
@Composable
fun cardFocusBorder(shape: Shape = RoundedCornerShape(8.dp)): CardBorder =
    CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape))
