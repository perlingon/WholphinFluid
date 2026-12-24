package com.github.damontecres.wholphin.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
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
import kotlin.math.abs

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
 * @param hasText the image shows overlaid text (a caption over the scene, a title card), so it
 * isn't used on cards; null when that hasn't been checked (only the black bars were)
 * @param crop black bars to cut away at the top and bottom, or null when there are none
 */
@Immutable
data class ChapterImageCheck(
    val hasText: Boolean?,
    val crop: VerticalCrop?,
)

/**
 * Checks chapter images once each, before they are shown on a card: whether they have black bars
 * at the top and bottom (letterboxing) and whether they show overlaid text. Results are kept in
 * memory and on disk, keyed by item, chapter and image tag (the tag changes when the image does),
 * so each image is only checked once per install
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

        /**
         * The result for the image with [key] if it has been checked before (including for text
         * when [needText]), else null
         */
        fun cached(
            key: String,
            needText: Boolean = true,
        ): ChapterImageCheck? {
            val check =
                memory[key]
                    ?: prefs.getString(KEY_VERSION + key, null)?.let(::decode)?.also { memory[key] = it }
            return check?.takeIf { !needText || it.hasText != null }
        }

        /**
         * Checks the image at [url] (fetched [ANALYSIS_WIDTH] wide) for black bars, and for text
         * when [needText]. Null if it couldn't be fetched or checked; that isn't saved, so it is
         * tried again next time
         */
        suspend fun analyze(
            key: String,
            url: String,
            needText: Boolean = true,
        ): ChapterImageCheck? {
            cached(key, needText)?.let { return it }
            return mutex.withLock {
                cached(key, needText)?.let { return@withLock it }
                try {
                    val bitmap = load(url) ?: return@withLock null
                    val crop = withContext(Dispatchers.Default) { findLetterbox(bitmap) }
                    val hasText = if (needText) hasOverlayText(bitmap, url) else null
                    ChapterImageCheck(hasText = hasText, crop = crop).also {
                        memory[key] = it
                        prefs.edit { putString(KEY_VERSION + key, encode(it)) }
                    }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not check chapter image %s", url)
                    null
                }
            }
        }

        /**
         * Whether the picture at [url] (fetched [ANALYSIS_WIDTH] wide) has text in it, such as a
         * title on a season or series backdrop, if that has been checked before; else null
         */
        fun cachedHasTitleText(url: String): Boolean? = cached(TITLE_KEY + url)?.hasText

        /**
         * Checks whether the picture at [url] (fetched [ANALYSIS_WIDTH] wide) has text in it, such
         * as a title. Unlike chapter images, any clear line of text counts, wherever it is. Null if
         * it couldn't be checked
         */
        suspend fun hasTitleText(url: String): Boolean? {
            val key = TITLE_KEY + url
            cached(key)?.let {
                Timber.tag(LOG_TAG).i("title check of %s -> hasText=%s (saved result)", url, it.hasText)
                return it.hasText
            }
            return mutex.withLock {
                cached(key)?.let { return@withLock it.hasText }
                try {
                    val bitmap = load(url) ?: return@withLock null
                    val hasText = hasText(bitmap, "title", url, ::isTitleLine)
                    val check = ChapterImageCheck(hasText = hasText, crop = null)
                    memory[key] = check
                    prefs.edit { putString(KEY_VERSION + key, encode(check)) }
                    hasText
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not check picture for text %s", url)
                    null
                }
            }
        }

        /**
         * Whether the logo at [url] has readable Latin text in it (read with ML Kit's Latin
         * recognizer, which finds nothing in Chinese, Japanese, Cyrillic etc.). A logo is often
         * see-through with light or dark letters, so it is tried on both a black and a white
         * background. Null if it couldn't be fetched or checked. Kept in memory only
         */
        suspend fun hasLatinLogoText(url: String): Boolean? {
            logoChecks[url]?.let { return it }
            return mutex.withLock {
                logoChecks[url]?.let { return@withLock it }
                try {
                    val bitmap = load(url) ?: return@withLock null
                    val result =
                        listOf(android.graphics.Color.BLACK, android.graphics.Color.WHITE).any { background ->
                            val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                            android.graphics.Canvas(flat).apply {
                                drawColor(background)
                                drawBitmap(bitmap, 0f, 0f, null)
                            }
                            hasLatinWord(flat)
                        }
                    logoChecks[url] = result
                    result
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not check logo %s", url)
                    null
                }
            }
        }

        private val logoChecks = ConcurrentHashMap<String, Boolean>()

        private suspend fun hasLatinWord(bitmap: Bitmap): Boolean {
            val text =
                suspendCancellableCoroutine { cont ->
                    recognizer
                        .process(InputImage.fromBitmap(bitmap, 0))
                        .addOnSuccessListener { cont.resume(it) }
                        .addOnFailureListener { cont.resumeWithException(it) }
                }
            // A word of at least three Latin letters; a guess that keeps stray marks in a Chinese
            // logo from counting
            return text.text.split(Regex("\\s+")).any { word ->
                word.count { it in 'A'..'Z' || it in 'a'..'z' } >= 3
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

        private suspend fun hasOverlayText(
            bitmap: Bitmap,
            url: String,
        ): Boolean = hasText(bitmap, "overlay", url, ::isOverlayLine)

        private suspend fun hasText(
            bitmap: Bitmap,
            kind: String,
            url: String,
            countsAsText: (String, Rect?, Float, Float, Int, Int) -> Boolean,
        ): Boolean {
            val text =
                suspendCancellableCoroutine { cont ->
                    recognizer
                        .process(InputImage.fromBitmap(bitmap, 0))
                        .addOnSuccessListener { cont.resume(it) }
                        .addOnFailureListener { cont.resumeWithException(it) }
                }
            // Logged (tag ChapterImage) so it can be seen what each picture was judged on
            var found = false
            text.textBlocks.forEach { block ->
                block.lines.forEach { line ->
                    val counts = countsAsText(line.text, line.boundingBox, line.angle, line.confidence, bitmap.width, bitmap.height)
                    found = found || counts
                    Timber
                        .tag(LOG_TAG)
                        .d(
                            "%s line \"%s\" confidence=%.2f height=%.3f angle=%.1f counts=%s",
                            kind,
                            line.text,
                            line.confidence,
                            (line.boundingBox?.height() ?: 0).toFloat() / bitmap.height,
                            line.angle,
                            counts,
                        )
                }
            }
            Timber.tag(LOG_TAG).i("%s check of %dx%d picture %s -> hasText=%s", kind, bitmap.width, bitmap.height, url, found)
            return found
        }

        companion object {
            /**
             * Width chapter images are fetched at for checking. A small caption (a short
             * place-and-year line near the bottom) has letters only about 5% of the height; ML Kit
             * wants them at least around 16 px tall, which this width gives for a 16:9 frame
             */
            const val ANALYSIS_WIDTH = 720

            const val LOG_TAG = "ChapterImage"

            private const val PREFS_NAME = "chapter_image_checks"

            // Keys of text checks of whole pictures (see hasTitleText), apart from chapter checks
            private const val TITLE_KEY = "title:"

            // A title on a backdrop: a word of at least this many letters, read with this
            // confidence, at least this share of the height tall. Guesses, to tune with examples
            private const val MIN_TITLE_LETTERS = 3
            private const val MIN_TITLE_CONFIDENCE = 0.6f
            private const val MIN_TITLE_HEIGHT_SHARE = 0.04f

            // Bumped when the rules change, so earlier results are checked again
            private const val KEY_VERSION = "v2:"

            // Overlaid text (captions, title cards) is set level and centred; text that is part of
            // the scene (signs, billboards, graffiti) is usually off centre, tilted or small. These
            // limits are guesses, to tune with real examples
            private const val MIN_LINE_LETTERS = 3
            private const val MAX_LINE_ANGLE = 4f
            private const val MIN_LINE_CONFIDENCE = 0.5f
            private const val MAX_CENTRE_OFFSET = 0.12f
            private const val MIN_LINE_HEIGHT_SHARE = 0.025f

            // A row is part of a black bar when nearly all of it is this dark (0-255). Not exactly
            // 0, since compressed images have some noise in the bars
            private const val BLACK_LUMA = 28
            private const val BLACK_ROW_SHARE = 0.98f

            // Bars thinner than this (share of the height, each) aren't worth cropping
            private const val MIN_BAR_SHARE = 0.02f

            // Never keep less than this, e.g. a mostly black frame
            private const val MIN_KEPT_SHARE = 0.4f

            /**
             * Whether a line of recognised text looks overlaid on the picture: at least a short
             * word, level, read with fair confidence, not tiny, and centred across the frame
             */
            internal fun isOverlayLine(
                text: String,
                box: Rect?,
                angle: Float,
                confidence: Float,
                width: Int,
                height: Int,
            ): Boolean {
                if (box == null || width <= 0 || height <= 0) return false
                val letters = text.count { it.isLetterOrDigit() }
                val centreOffset = abs(box.exactCenterX() / width - 0.5f)
                return letters >= MIN_LINE_LETTERS &&
                    abs(angle) <= MAX_LINE_ANGLE &&
                    confidence >= MIN_LINE_CONFIDENCE &&
                    centreOffset <= MAX_CENTRE_OFFSET &&
                    box.height() >= height * MIN_LINE_HEIGHT_SHARE
            }

            /**
             * Whether a line of recognised text looks like a title in the picture: at least a
             * short word, read with fair confidence and not tiny. Where it sits doesn't matter
             */
            @Suppress("UNUSED_PARAMETER")
            internal fun isTitleLine(
                text: String,
                box: Rect?,
                angle: Float,
                confidence: Float,
                width: Int,
                height: Int,
            ): Boolean {
                if (box == null || height <= 0) return false
                return text.count { it.isLetterOrDigit() } >= MIN_TITLE_LETTERS &&
                    confidence >= MIN_TITLE_CONFIDENCE &&
                    box.height() >= height * MIN_TITLE_HEIGHT_SHARE
            }

            private fun encode(check: ChapterImageCheck): String =
                listOf(
                    when (check.hasText) {
                        true -> "1"
                        false -> "0"
                        null -> "-"
                    },
                    check.crop?.top?.toString() ?: "",
                    check.crop?.bottom?.toString() ?: "",
                ).joinToString("|")

            private fun decode(value: String): ChapterImageCheck? {
                val parts = value.split("|")
                if (parts.size != 3) return null
                val top = parts[1].toFloatOrNull()
                val bottom = parts[2].toFloatOrNull()
                return ChapterImageCheck(
                    hasText =
                        when (parts[0]) {
                            "1" -> true
                            "0" -> false
                            else -> null
                        },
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
