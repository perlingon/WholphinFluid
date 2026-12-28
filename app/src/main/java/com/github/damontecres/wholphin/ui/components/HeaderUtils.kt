package com.github.damontecres.wholphin.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.damontecres.wholphin.ui.theme.FluidLayout

object HeaderUtils {
    val topPadding = 58.dp

    // Movie and series pages: the logo a little closer to the top, and a little lower than
    // elsewhere (tuning values)
    val detailTopPadding = 48.dp
    val detailLogoMaxWidth = 240.dp
    val detailLogoMaxHeight = 60.dp
    val bottomPadding = 32.dp

    // Left indent of the title and details on every page; follows the screen's shape
    val startPadding: Dp
        @Composable
        get() = FluidLayout.headlineInset()

    val padding: PaddingValues
        @Composable
        get() = PaddingValues(top = topPadding, bottom = bottomPadding, start = startPadding)

    val height = 196.dp

    val logoHeight = 60.dp

    // Height of the carousel pages' header (home and library pages): taller on 16:9, where the
    // carousel sits lower and the logo and plot get the room (see FluidLayout.headerExtraHeight)
    val carouselHeight: Dp
        @Composable
        get() = height + FluidLayout.headerExtraHeight()

    val modifier: Modifier
        @Composable
        get() =
            Modifier
                .padding(padding)
                .height(carouselHeight)
}
