package com.github.damontecres.wholphin.ui.playback

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.github.damontecres.wholphin.R

/**
 * The size-mode button in the player controls: shows the icon of the current mode and
 * [onCycle] moves on to the next one. Null where there is no such button (MPV, music).
 */
data class VideoSizeCycle(
    val current: ContentScale,
    val onCycle: () -> Unit,
)

val LocalVideoSizeCycle = staticCompositionLocalOf<VideoSizeCycle?> { null }

/** The modes the button loops through, in order. The others stay in the settings menu. */
val videoSizeCycle = listOf(ContentScale.Fit, ContentScale.Crop, ContentScale.FillBounds)

/** The mode after [current]; a mode outside the loop (picked in the menu) goes to the first one. */
fun nextVideoSize(current: ContentScale): ContentScale {
    val index = videoSizeCycle.indexOf(current)
    return if (index < 0) videoSizeCycle.first() else videoSizeCycle[(index + 1) % videoSizeCycle.size]
}

@DrawableRes
fun videoSizeIcon(scale: ContentScale): Int =
    when (scale) {
        ContentScale.Crop -> R.drawable.ic_size_crop
        ContentScale.FillBounds -> R.drawable.ic_size_fill
        ContentScale.FillWidth -> R.drawable.ic_size_fill_width
        ContentScale.FillHeight -> R.drawable.ic_size_fill_height
        ContentScale.None -> R.drawable.ic_size_none
        else -> R.drawable.ic_size_fit
    }

@StringRes
fun videoSizeLabel(scale: ContentScale): Int = playbackScaleOptions[scale] ?: R.string.content_scale_fit

/**
 * How big the picture is under [scale] compared with Fit, as width and height factors.
 * Crop on a wider-than-screen film gives about 1.35 in both. Video Adjust adds these to its
 * zoom and pixel ratio, so what it shows matches the chosen mode.
 */
fun videoSizeBase(
    videoSize: Size?,
    screenWidth: Dp,
    screenHeight: Dp,
    scale: ContentScale,
): Size {
    if (videoSize == null || videoSize.width <= 0f || videoSize.height <= 0f) return Size(1f, 1f)
    val dst = Size(screenWidth.value, screenHeight.value)
    val fit = ContentScale.Fit.computeScaleFactor(videoSize, dst)
    val mode = scale.computeScaleFactor(videoSize, dst)
    if (fit.scaleX <= 0f || fit.scaleY <= 0f) return Size(1f, 1f)
    return Size(mode.scaleX / fit.scaleX, mode.scaleY / fit.scaleY)
}
