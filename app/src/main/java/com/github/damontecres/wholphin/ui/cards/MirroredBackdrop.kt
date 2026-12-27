package com.github.damontecres.wholphin.ui.cards

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.github.damontecres.wholphin.services.BackdropMirrors

/**
 * Flips a card's backdrop left to right when the server shows that backdrop mirrored on the page
 * (see BackdropMirrors). Cards get the plain picture, not the masked one, only mirrored. Anything
 * that is not a Jellyfin backdrop URL is left as it is
 */
fun Modifier.mirroredBackdrop(imageUrl: String?): Modifier =
    if (BackdropMirrors.isMirrored(imageUrl)) graphicsLayer { scaleX = -1f } else this
