package com.github.damontecres.wholphin.ui.playback

import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Gap between each side of the screen and the picture area of the playing video, see
 * [displayedPictureWidth]. Zero outside playback
 * or when the picture fills the screen
 */
val LocalPictureSideInset = compositionLocalOf { 0.dp }

@Composable
fun rememberPictureSideInsetPx(): Int = with(LocalDensity.current) { LocalPictureSideInset.current.roundToPx() }

/**
 * Moves a dialog window that opens at the left or right edge of the screen in by [px], so it sits
 * over the picture. With START/END gravity the window's x is the offset from that edge
 */
fun Window.insetFromSide(px: Int) {
    if (attributes.x != px) {
        attributes = attributes.apply { x = px }
    }
}

fun pictureSideInset(
    screenWidth: Dp,
    pictureWidth: Dp,
): Dp = ((screenWidth - pictureWidth) / 2).coerceAtLeast(0.dp)

/**
 * Width of the picture the viewer actually sees: the video fitted to the screen with
 * [contentScale], then widened by the zoom and pixel ratio of [transform], clipped to the screen.
 * The overlay (controls, title, back button) follows this width, so it grows when a 16:9 video is
 * zoomed to full width and shrinks for a narrower picture. Null while the video size is unknown.
 *
 * Horizontal shift is ignored, so the overlay stays centred.
 */
fun displayedPictureWidth(
    videoSize: Size?,
    screenWidth: Dp,
    screenHeight: Dp,
    contentScale: ContentScale,
    transform: VideoTransform,
    minWidth: Dp,
): Dp? {
    if (videoSize == null || videoSize.width <= 0f || videoSize.height <= 0f) return null
    val dst = Size(screenWidth.value, screenHeight.value)
    val scale = contentScale.computeScaleFactor(videoSize, dst)
    val fitted = videoSize.width * scale.scaleX
    val shown = fitted * transform.zoom * transform.pixelRatio
    return shown.dp.coerceIn(minOf(minWidth, screenWidth), screenWidth)
}
