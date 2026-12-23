package com.github.damontecres.wholphin.ui.cards

import android.content.Context
import android.graphics.Bitmap
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.github.damontecres.wholphin.services.VerticalCrop
import com.github.damontecres.wholphin.ui.components.CornerLightTransformation
import kotlin.math.roundToInt

/**
 * Cuts an image down to [crop], e.g. to remove black bars at the top and bottom of a chapter
 * image, so that it then fills the card zoomed in
 */
class VerticalCropTransformation(
    private val crop: VerticalCrop,
) : Transformation() {
    override val cacheKey: String = "verticalCrop-${crop.top}-${crop.bottom}"

    override suspend fun transform(
        input: Bitmap,
        size: Size,
    ): Bitmap {
        val top = (input.height * crop.top).roundToInt().coerceIn(0, input.height - 1)
        val bottom = (input.height * crop.bottom).roundToInt().coerceIn(top + 1, input.height)
        if (top == 0 && bottom == input.height) return input
        return Bitmap.createBitmap(input, 0, top, input.width, bottom - top)
    }
}

/**
 * The Coil model for [url], cropped to [crop] when there is one. With [measureLogoCorner] the
 * picture's bottom left corner is also measured (see [CornerLightTransformation]), for a card that
 * draws a logo there
 */
fun croppedImageModel(
    context: Context,
    url: String,
    crop: VerticalCrop?,
    measureLogoCorner: Boolean = false,
): Any =
    if (crop == null && !measureLogoCorner) {
        url
    } else {
        ImageRequest
            .Builder(context)
            .data(url)
            .transformations(
                listOfNotNull(
                    crop?.let { VerticalCropTransformation(it) },
                    if (measureLogoCorner) CornerLightTransformation(url) else null,
                ),
            ).build()
    }
