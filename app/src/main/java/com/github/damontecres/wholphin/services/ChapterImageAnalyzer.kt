package com.github.damontecres.wholphin.services

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The part of an image to keep, top to bottom, as shares of its height (0 = top, 1 = bottom)
 */
@Immutable
data class VerticalCrop(
    val top: Float,
    val bottom: Float,
) {
    val keptShare: Float get() = bottom - top
}

/**
 * What [ChapterImageAnalyzer] found in a chapter image
 *
 * @param hasText the image shows text (credits, signs, title cards), so it isn't used on cards
 * @param crop black bars to cut away at the top and bottom, or null when there are none
 */
@Immutable
data class ChapterImageCheck(
    val hasText: Boolean,
    val crop: VerticalCrop?,
)

/**
 * Checks chapter images once each, before they are shown on a card: whether they have black bars
 * at the top and bottom (letterboxing) and whether they show text. Results are kept in memory and
 * on disk, keyed by the image's tag, which changes when the image does, so each image is only
 * checked once per install
 */
@Singleton
class ChapterImageAnalyzer
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val memory = ConcurrentHashMap<String, ChapterImageCheck>()
        private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

        // One image at a time, so a row of cards doesn't load the box all at once
        private val mutex = Mutex()

        private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

        /** The result for the image with [tag] if it has been checked before, else null */
        fun cached(tag: String): ChapterImageCheck? = memory[tag] ?: prefs.getString(tag, null)?.let(::decode)?.also { memory[tag] = it }

        /**
         * Checks the image at [url] (fetched [ANALYSIS_WIDTH] wide). Null if it
         * couldn't be fetched or checked; that isn't saved, so it is tried again next time
         */
        suspend fun analyze(
            tag: String,
            url: String,
        ): ChapterImageCheck? {
            cached(tag)?.let { return it }
            return mutex.withLock {
                cached(tag)?.let { return@withLock it }
                try {
                    val bitmap = load(url) ?: return@withLock null
                    val crop = withContext(Dispatchers.Default) { findLetterbox(bitmap) }
                    val hasText = hasText(bitmap)
                    ChapterImageCheck(hasText = hasText, crop = crop).also {
                        memory[tag] = it
                        prefs.edit { putString(tag, encode(it)) }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not check chapter image %s", url)
                    null
                }
            }
        }

        private suspend fun load(url: String): Bitmap? {
            val request =
                ImageRequest
                    .Builder(context)
                    .data(url)
                    // The pixels are read, which a hardware bitmap doesn't allow
                    .allowHardware(false)
                    .build()
            val result = context.imageLoader.execute(request)
            return (result as? SuccessResult)?.image?.toBitmap()
        }

        private suspend fun hasText(bitmap: Bitmap): Boolean {
            val text =
                suspendCancellableCoroutine { cont ->
                    recognizer
                        .process(InputImage.fromBitmap(bitmap, 0))
                        .addOnSuccessListener { cont.resume(it) }
                        .addOnFailureListener { cont.resumeWithException(it) }
                }
            // A few stray letters are often found in busy textures, so only count a real word or
            // more (a guess at a good limit, to tune if it skips or lets through too many)
            val letters = text.text.count { it.isLetterOrDigit() }
            return letters >= MIN_TEXT_LETTERS
        }

        companion object {
            /**
             * Width chapter images are fetched at for checking. A small caption (a short
             * place-and-year line near the bottom) has letters only about 5% of the height; ML Kit
             * wants them at least around 16 px tall, which this width gives for a 16:9 frame
             */
            const val ANALYSIS_WIDTH = 720

            private const val PREFS_NAME = "chapter_image_checks"
            private const val MIN_TEXT_LETTERS = 4

            // A row is part of a black bar when nearly all of it is this dark (0-255). Not exactly
            // 0, since compressed images have some noise in the bars
            private const val BLACK_LUMA = 28
            private const val BLACK_ROW_SHARE = 0.98f

            // Bars thinner than this (share of the height, each) aren't worth cropping
            private const val MIN_BAR_SHARE = 0.02f

            // Never keep less than this, e.g. a mostly black frame
            private const val MIN_KEPT_SHARE = 0.4f

            private fun encode(check: ChapterImageCheck): String =
                listOf(
                    if (check.hasText) "1" else "0",
                    check.crop?.top?.toString() ?: "",
                    check.crop?.bottom?.toString() ?: "",
                ).joinToString("|")

            private fun decode(value: String): ChapterImageCheck? {
                val parts = value.split("|")
                if (parts.size != 3) return null
                val top = parts[1].toFloatOrNull()
                val bottom = parts[2].toFloatOrNull()
                return ChapterImageCheck(
                    hasText = parts[0] == "1",
                    crop = if (top != null && bottom != null) VerticalCrop(top, bottom) else null,
                )
            }

            /**
             * The part between black bars at the top and bottom, or null when there are none
             */
            internal fun findLetterbox(bitmap: Bitmap): VerticalCrop? {
                val width = bitmap.width
                val height = bitmap.height
                if (width == 0 || height < 10) return null
                val row = IntArray(width)

                fun isBlackRow(y: Int): Boolean {
                    bitmap.getPixels(row, 0, width, 0, y, width, 1)
                    var dark = 0
                    for (pixel in row) {
                        val r = (pixel shr 16) and 0xFF
                        val g = (pixel shr 8) and 0xFF
                        val b = pixel and 0xFF
                        val luma = (r * 299 + g * 587 + b * 114) / 1000
                        if (luma <= BLACK_LUMA) dark++
                    }
                    return dark >= width * BLACK_ROW_SHARE
                }

                var top = 0
                while (top < height / 2 && isBlackRow(top)) top++
                var bottom = height
                while (bottom > height / 2 && isBlackRow(bottom - 1)) bottom--

                val topShare = top.toFloat() / height
                val bottomShare = bottom.toFloat() / height
                val hasBars = topShare >= MIN_BAR_SHARE || (1f - bottomShare) >= MIN_BAR_SHARE
                return if (hasBars && bottomShare - topShare >= MIN_KEPT_SHARE) {
                    VerticalCrop(topShare, bottomShare)
                } else {
                    null
                }
            }
        }
    }
