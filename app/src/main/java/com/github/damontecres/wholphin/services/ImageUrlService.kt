package com.github.damontecres.wholphin.services

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.Chapter
import com.github.damontecres.wholphin.ui.components.LogoLanguage
import kotlinx.coroutines.CancellationException
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.model.UUID
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageFormat
import org.jellyfin.sdk.model.api.ImageType
import timber.log.Timber
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.time.Duration

/**
 * Provides image URLs for items with several convenience methods
 *
 * This is available in compose UI code via [com.github.damontecres.wholphin.ui.LocalImageUrlService]
 */
@Singleton
class ImageUrlService
    @Inject
    constructor(
        private val api: ApiClient,
        // Null in tests; skips the checks, so chapter images are shown as they are
        private val chapterImageAnalyzer: ChapterImageAnalyzer? = null,
    ) {
        fun getItemImageUrl(
            itemId: UUID,
            itemType: BaseItemKind,
            seriesId: UUID?,
            useSeriesForPrimary: Boolean,
            imageType: ImageType,
            imageTags: Map<ImageType, String?>,
            backdropTags: List<String>,
            parentThumbId: UUID? = null,
            parentBackdropId: UUID? = null,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
            seriesPrimaryTag: String? = null,
            parentLogoId: UUID? = null,
            parentLogoTag: String? = null,
            parentThumbTag: String? = null,
            parentBackdropTags: List<String> = emptyList(),
            seasonNumber: Int? = null,
        ): String? =
            when (imageType) {
                ImageType.LOGO -> {
                    if (seriesId != null && (itemType == BaseItemKind.EPISODE || itemType == BaseItemKind.SEASON)) {
                        getItemImageUrl(
                            itemId = seriesId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = parentLogoTag.takeIf { parentLogoId == seriesId },
                        )
                    } else {
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = imageTags[imageType],
                        )
                    }
                }

                ImageType.BACKDROP,
                -> {
                    if (itemType == BaseItemKind.SEASON && backdropTags.isNotEmpty()) {
                        // A season with a backdrop of its own
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = backdropTags.first(),
                        )
                    } else if (itemType == BaseItemKind.EPISODE &&
                        parentBackdropId != null &&
                        parentBackdropId != seriesId &&
                        parentBackdropTags.isNotEmpty()
                    ) {
                        // The episode's season has a backdrop of its own (Jellyfin points to the
                        // closest parent with one)
                        getItemImageUrl(
                            itemId = parentBackdropId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = parentBackdropTags.first(),
                        )
                    } else if (seriesId != null && (itemType == BaseItemKind.EPISODE || itemType == BaseItemKind.SEASON)) {
                        seriesBackdropUrl(
                            seriesId = seriesId,
                            seriesBackdropTags = parentBackdropTags.takeIf { parentBackdropId == seriesId }.orEmpty(),
                            seasonNumber = seasonNumber,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                        )
                    } else if (backdropTags.isNotEmpty()) {
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = backdropTags.first(),
                        )
                    } else {
                        null
                    }
                }

                ImageType.THUMB -> {
                    if (useSeriesForPrimary && parentThumbId != null &&
                        (itemType == BaseItemKind.EPISODE || itemType == BaseItemKind.SEASON)
                    ) {
                        // Use parent's thumb
                        getItemImageUrl(
                            itemId = parentThumbId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = parentThumbTag,
                        )
                    } else if (useSeriesForPrimary && parentBackdropId != null &&
                        (itemType == BaseItemKind.EPISODE || itemType == BaseItemKind.SEASON)
                    ) {
                        // No parent thumb, so use backdrop instead
                        seriesBackdropUrl(
                            seriesId = parentBackdropId,
                            seriesBackdropTags = parentBackdropTags,
                            seasonNumber = seasonNumber,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                        )
                    } else if (parentThumbId != null && itemType == BaseItemKind.SEASON && imageType !in imageTags) {
                        getItemImageUrl(
                            itemId = parentThumbId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = parentThumbTag,
                        )
                    } else if (useSeriesForPrimary &&
                        parentThumbId == null &&
                        itemType == BaseItemKind.EPISODE &&
                        imageType !in imageTags
                    ) {
                        // Workaround to fall back to episode image if no parent thumb
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = ImageType.PRIMARY,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = imageTags[ImageType.PRIMARY],
                        )
                    } else if (itemType == BaseItemKind.EPISODE &&
                        imageType !in imageTags &&
                        ImageType.PRIMARY in imageTags
                    ) {
                        // An episode without a thumb of its own: its still
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = ImageType.PRIMARY,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = imageTags[ImageType.PRIMARY],
                        )
                    } else if (imageType !in imageTags && backdropTags.isNotEmpty()) {
                        // If no thumb, use backdrop if available
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = ImageType.BACKDROP,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = backdropTags.first(),
                        )
                    } else {
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = imageTags[imageType],
                        )
                    }
                }

                ImageType.PRIMARY,
                ImageType.BANNER,
                -> {
                    if (useSeriesForPrimary && seriesId != null &&
                        (itemType == BaseItemKind.EPISODE || itemType == BaseItemKind.SEASON)
                    ) {
                        getItemImageUrl(
                            itemId = seriesId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = seriesPrimaryTag.takeIf { imageType == ImageType.PRIMARY },
                        )
                    } else if (seriesId != null && itemType == BaseItemKind.SEASON && imageType !in imageTags) {
                        getItemImageUrl(
                            itemId = seriesId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = seriesPrimaryTag.takeIf { imageType == ImageType.PRIMARY },
                        )
                    } else {
                        getItemImageUrl(
                            itemId = itemId,
                            imageType = imageType,
                            fillWidth = fillWidth,
                            fillHeight = fillHeight,
                            tag = imageTags[imageType],
                        )
                    }
                }

                else -> {
                    getItemImageUrl(
                        itemId = itemId,
                        imageType = imageType,
                        fillWidth = fillWidth,
                        fillHeight = fillHeight,
                        tag = imageTags[imageType],
                    )
                }
            }

        fun getItemImageUrl(
            item: BaseItem?,
            imageType: ImageType,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
            useSeriesForPrimary: Boolean? = null,
        ): String? =
            if (item != null) {
                getItemImageUrl(
                    itemId = item.id,
                    itemType = item.type,
                    seriesId = item.data.seriesId,
                    useSeriesForPrimary = useSeriesForPrimary ?: item.useSeriesForPrimary,
                    imageTags = item.data.imageTags.orEmpty(),
                    imageType = imageType,
                    parentThumbId = item.data.parentThumbItemId,
                    parentBackdropId = item.data.parentBackdropItemId,
                    backdropTags = item.data.backdropImageTags.orEmpty(),
                    fillWidth = fillWidth,
                    fillHeight = fillHeight,
                    seriesPrimaryTag = item.data.seriesPrimaryImageTag,
                    parentLogoId = item.data.parentLogoItemId,
                    parentLogoTag = item.data.parentLogoImageTag,
                    parentThumbTag = item.data.parentThumbImageTag,
                    parentBackdropTags = item.data.parentBackdropImageTags.orEmpty(),
                    seasonNumber =
                        when (item.type) {
                            BaseItemKind.EPISODE -> item.data.parentIndexNumber
                            BaseItemKind.SEASON -> item.data.indexNumber
                            else -> null
                        },
                )
            } else {
                null
            }

        /**
         * One of a series' backdrops for one of its seasons: a series usually has several, so each
         * season gets a different one where it can (season 1 the first, season 2 the second and so
         * on, starting over when there are more seasons than backdrops)
         */
        fun seriesBackdropUrl(
            seriesId: UUID,
            seriesBackdropTags: List<String>,
            seasonNumber: Int?,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
        ): String? {
            val index =
                if (seasonNumber == null || seriesBackdropTags.size < 2) {
                    0
                } else {
                    // Specials (season 0) get the last one
                    (seasonNumber - 1).mod(seriesBackdropTags.size)
                }
            return getItemImageUrl(
                itemId = seriesId,
                imageType = ImageType.BACKDROP,
                fillWidth = fillWidth,
                fillHeight = fillHeight,
                tag = seriesBackdropTags.getOrNull(index),
                imageIndex = index.takeIf { it > 0 },
            )
        }

        /**
         * The page backdrop for one season of [series], see [seriesBackdropUrl]
         */
        fun getSeasonPageBackdropUrl(
            series: BaseItem,
            seasonNumber: Int?,
        ): String? =
            seriesBackdropUrl(
                seriesId = series.id,
                seriesBackdropTags = series.data.backdropImageTags.orEmpty(),
                seasonNumber = seasonNumber,
                fillWidth = pageBackdropWidth,
            )

        fun getItemImageUrl(
            itemId: UUID,
            imageType: ImageType,
            maxWidth: Int? = null,
            maxHeight: Int? = null,
            width: Int? = null,
            height: Int? = null,
            quality: Int? = QUALITY,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
            tag: String? = null,
            format: ImageFormat? = null,
            percentPlayed: Double? = null,
            unplayedCount: Int? = null,
            blur: Int? = null,
            backgroundColor: String? = null,
            foregroundLayer: String? = null,
            imageIndex: Int? = null,
        ): String? {
            if (api.baseUrl.isNullOrBlank()) return null
            return api.imageApi.getItemImageUrl(
                itemId = itemId,
                imageType = imageType,
                maxWidth = maxWidth,
                maxHeight = maxHeight,
                width = width?.takeIf { it > 0 },
                height = height?.takeIf { it > 0 },
                quality = quality,
                fillWidth = fillWidth?.takeIf { it > 0 },
                fillHeight = fillHeight?.takeIf { it > 0 },
                tag = tag,
                format = format,
                percentPlayed = percentPlayed,
                unplayedCount = unplayedCount,
                blur = blur,
                backgroundColor = backgroundColor,
                foregroundLayer = foregroundLayer,
                imageIndex = imageIndex,
            )
        }

        // Per logo owner: the index of the first logo with readable Latin text, empty if none
        private val readableLogos = ConcurrentHashMap<UUID, Optional<Int>>()

        /** Whose logos [item] shows: an episode's or season's series, else the item itself */
        private fun logoOwner(item: BaseItem): UUID? =
            if (item.type == BaseItemKind.EPISODE || item.type == BaseItemKind.SEASON) item.data.seriesId else item.id

        /**
         * For an item whose title is not in Latin script (see [LogoLanguage]): the image index of
         * the first of the owner's logos (an episode's series' logos) that has readable Latin
         * text, e.g. an English logo next to a Chinese one. Null when there is none. When the
         * check can't be made, 0 (the normal logo)
         */
        suspend fun readableLogoIndex(item: BaseItem): Int? {
            val analyzer = chapterImageAnalyzer ?: return 0
            val ownerId = logoOwner(item) ?: return null
            readableLogos[ownerId]?.let { return it.orElse(null) }
            val found =
                try {
                    api.imageApi
                        .getItemImageInfos(ownerId)
                        .content
                        .filter { it.imageType == ImageType.LOGO }
                        .map { it.imageIndex ?: 0 }
                        .sorted()
                        .firstOrNull { index ->
                            val url =
                                getItemImageUrl(
                                    itemId = ownerId,
                                    imageType = ImageType.LOGO,
                                    maxWidth = LOGO_CHECK_WIDTH,
                                    format = ImageFormat.PNG,
                                    imageIndex = index.takeIf { it > 0 },
                                )
                            url != null && analyzer.hasLatinLogoText(url) == true
                        }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    Timber.w(ex, "Could not list logos for %s", ownerId)
                    // Not saved, so it is tried again; meanwhile the logo is shown as it is
                    return 0
                }
            readableLogos[ownerId] = Optional.ofNullable(found)
            return found
        }

        /**
         * The logo to show for [item]: its [normalUrl], or where the title is not in Latin script
         * the first logo with readable text, or null (title as text) when there is none
         */
        suspend fun readableLogoUrl(
            item: BaseItem,
            normalUrl: String?,
        ): String? {
            if (normalUrl == null || !LogoLanguage.shouldHideLogo(item)) return normalUrl
            val ownerId = logoOwner(item) ?: return null
            val index = readableLogoIndex(item) ?: return null
            return if (index == 0) normalUrl else getItemImageUrl(ownerId, ImageType.LOGO, imageIndex = index)
        }

        fun getUserImageUrl(userId: UUID) = api.imageApi.getUserImageUrl(userId)

        /**
         * Just a convenient way to get the image URL and remember it
         */
        @Composable
        fun rememberImageUrl(
            item: BaseItem?,
            imageType: ImageType = ImageType.PRIMARY,
        ) = remember(item, imageType) {
            if (item != null) {
                getItemImageUrl(item, imageType)
            } else {
                null
            }
        }

        /**
         * Chapters with an image, per movie, so each movie is looked up once per app session. An
         * empty list means the movie has no chapter images
         */
        private val chapterImages = ConcurrentHashMap<UUID, List<Chapter>>()

        /**
         * A movie that has been partly watched shows the image of the chapter it stopped in on its
         * wide (thumb/backdrop) cards, instead of its backdrop
         */
        fun usesResumeChapterImage(
            item: BaseItem,
            imageType: ImageType,
        ): Boolean =
            item.type == BaseItemKind.MOVIE &&
                (imageType == ImageType.THUMB || imageType == ImageType.BACKDROP) &&
                item.imageUrlOverride == null &&
                !item.played &&
                item.playbackPosition > Duration.ZERO

        /**
         * The movie's chapters with an image if they are already known (fetched with the item or
         * looked up before), else null
         */
        fun knownChapterImages(item: BaseItem): List<Chapter>? =
            chapterImages[item.id]
                ?: item.data.chapters?.let {
                    Chapter.fromDto(item.data).filter { chapter -> chapter.tag != null }.also { chapters ->
                        chapterImages[item.id] = chapters
                    }
                }

        /**
         * Looks up the movie's chapters with an image. Rows don't fetch chapters with their items
         * (that would make every row's response much larger), so this asks for the one movie
         */
        suspend fun loadChapterImages(item: BaseItem): List<Chapter> {
            knownChapterImages(item)?.let { return it }
            return try {
                val dto = api.libraryApi.getItem(item.id).content
                Chapter
                    .fromDto(dto)
                    .filter { it.tag != null }
                    .also { chapterImages[item.id] = it }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // Not cached, so it is tried again next time the card is shown
                Timber.w(ex, "Could not look up chapters for %s", item.id)
                emptyList()
            }
        }

        /**
         * The image of the chapter a video stopped in at [position] (the last chapter with an
         * image that starts at or before it), once it has been checked: none when the video has no
         * chapter images there or the image shows text, and cropped when it has black bars at the
         * top and bottom (see [ChapterImageAnalyzer]). Null when that isn't known yet, see
         * [loadStoppedInChapterImage]
         */
        fun knownStoppedInChapterImage(
            item: BaseItem,
            position: Duration,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
        ): ChapterImageState? {
            val chapters = knownChapterImages(item) ?: return null
            val chapter = Chapter.stoppedIn(chapters, position) ?: return ChapterImageState.NONE
            val analyzer = chapterImageAnalyzer ?: return chapterImageState(chapter, null, null, fillWidth, fillHeight)
            val check = analyzer.cached(analysisKey(chapter)) ?: return null
            if (check.hasText == true || check.crop == null) {
                return chapterImageState(chapter, check, null, fillWidth, fillHeight)
            }
            // Bars found: the chapters on either side decide whether they are really bars
            val neighbourChecks =
                neighbours(chapters, chapter).map { analyzer.cached(analysisKey(it), needText = false) ?: return null }
            return chapterImageState(chapter, check, barsConfirmed(check.crop, neighbourChecks), fillWidth, fillHeight)
        }

        /** Like [knownStoppedInChapterImage], looking up and checking what isn't known yet */
        suspend fun loadStoppedInChapterImage(
            item: BaseItem,
            position: Duration,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
        ): ChapterImageState {
            knownStoppedInChapterImage(item, position, fillWidth, fillHeight)?.let { return it }
            val chapters = loadChapterImages(item)
            val chapter = Chapter.stoppedIn(chapters, position) ?: return ChapterImageState.NONE
            val analyzer = chapterImageAnalyzer ?: return chapterImageState(chapter, null, null, fillWidth, fillHeight)
            // When a check fails, the image is shown as it is
            val check =
                analyzer.analyze(analysisKey(chapter), chapterUrl(chapter, fillWidth = ChapterImageAnalyzer.ANALYSIS_WIDTH))
                    ?: return chapterImageState(chapter, null, null, fillWidth, fillHeight)
            if (check.hasText == true || check.crop == null) {
                return chapterImageState(chapter, check, null, fillWidth, fillHeight)
            }
            val neighbourChecks =
                neighbours(chapters, chapter).map {
                    analyzer.analyze(
                        analysisKey(it),
                        chapterUrl(it, fillWidth = ChapterImageAnalyzer.ANALYSIS_WIDTH),
                        needText = false,
                    ) ?: return chapterImageState(chapter, check, null, fillWidth, fillHeight)
                }
            return chapterImageState(chapter, check, barsConfirmed(check.crop, neighbourChecks), fillWidth, fillHeight)
        }

        /** The chapters with an image just before and just after [chapter] */
        private fun neighbours(
            chapters: List<Chapter>,
            chapter: Chapter,
        ): List<Chapter> {
            val index = chapters.indexOf(chapter)
            return listOfNotNull(chapters.getOrNull(index - 1), chapters.getOrNull(index + 1))
        }

        /**
         * [crop] when the chapter images either side have the same black bars (so it's the
         * film's letterboxing, not a dark scene), else null. With no chapter on either side, the
         * image's own bars are trusted
         */
        private fun barsConfirmed(
            crop: VerticalCrop,
            neighbourChecks: List<ChapterImageCheck>,
        ): VerticalCrop? =
            crop.takeIf {
                neighbourChecks.all { other ->
                    val otherCrop = other.crop
                    otherCrop != null &&
                        abs(otherCrop.top - crop.top) <= SAME_BARS_TOLERANCE &&
                        abs(otherCrop.bottom - crop.bottom) <= SAME_BARS_TOLERANCE
                }
            }

        private fun analysisKey(chapter: Chapter) = "${chapter.itemId}-${chapter.index}-${chapter.tag}"

        private fun chapterUrl(
            chapter: Chapter,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
        ): String =
            getItemImageUrl(
                itemId = chapter.itemId,
                imageType = ImageType.CHAPTER,
                fillWidth = fillWidth,
                fillHeight = fillHeight,
                tag = chapter.tag,
                imageIndex = chapter.index,
            ).orEmpty()

        private fun chapterImageState(
            chapter: Chapter,
            check: ChapterImageCheck?,
            crop: VerticalCrop?,
            fillWidth: Int?,
            fillHeight: Int?,
        ): ChapterImageState {
            if (check?.hasText == true) return ChapterImageState.NONE
            // Fetched taller when the bars are cut away, so what is left still fills the height
            val height =
                if (crop != null && fillHeight != null) {
                    ceil(fillHeight / crop.keptShare).toInt()
                } else {
                    fillHeight
                }
            return ChapterImageState(
                pending = false,
                url = chapterUrl(chapter, fillWidth, height),
                crop = crop,
            )
        }

        /**
         * [loadStoppedInChapterImage] for compose: pending until it is known, so the caller can wait
         * rather than first show another image and then swap it. Not pending and no URL when
         * [enabled] is false
         */
        @Composable
        fun rememberStoppedInChapterImage(
            item: BaseItem?,
            position: Duration,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
            enabled: Boolean = true,
        ): ChapterImageState {
            val wanted = enabled && item != null && position > Duration.ZERO
            val state by produceState(
                initialValue =
                    if (wanted && item != null) {
                        knownStoppedInChapterImage(item, position, fillWidth, fillHeight) ?: ChapterImageState.PENDING
                    } else {
                        ChapterImageState.NONE
                    },
                item?.id,
                position,
                fillWidth,
                fillHeight,
                wanted,
            ) {
                value =
                    if (wanted && item != null) {
                        knownStoppedInChapterImage(item, position, fillWidth, fillHeight)
                            ?: loadStoppedInChapterImage(item, position, fillWidth, fillHeight)
                    } else {
                        ChapterImageState.NONE
                    }
            }
            return state
        }

        /**
         * The image URL for an item's card. Like [getItemImageUrl], except that a partly watched
         * movie shows the image of the chapter it stopped in where it has a usable one (see
         * [usesResumeChapterImage] and [rememberStoppedInChapterImage]). While that is being looked
         * up, [CardImageUrl.pending] is true and there is no URL yet, so the card doesn't first
         * show the backdrop and then swap it
         */
        @Composable
        fun rememberCardImageUrl(
            item: BaseItem?,
            imageType: ImageType,
            fillWidth: Int? = null,
            fillHeight: Int? = null,
            useSeriesForPrimary: Boolean? = null,
            useImageUrlOverride: Boolean = true,
        ): CardImageUrl {
            val wantsChapter = remember(item, imageType) { item != null && usesResumeChapterImage(item, imageType) }
            val chapterImage =
                rememberStoppedInChapterImage(
                    item = item,
                    position = item?.playbackPosition ?: Duration.ZERO,
                    fillWidth = fillWidth,
                    fillHeight = fillHeight,
                    enabled = wantsChapter,
                )
            val pending = wantsChapter && chapterImage.pending
            val chapterUrl = chapterImage.url?.takeIf { wantsChapter }
            val url =
                remember(item, imageType, fillWidth, fillHeight, useSeriesForPrimary, useImageUrlOverride, chapterUrl, pending) {
                    if (item == null || pending) {
                        null
                    } else {
                        chapterUrl
                            ?: item.imageUrlOverride?.takeIf { useImageUrlOverride }
                            ?: getItemImageUrl(
                                item,
                                imageType,
                                fillWidth = fillWidth,
                                fillHeight = fillHeight,
                                useSeriesForPrimary = useSeriesForPrimary,
                            )
                    }
                }
            val crop = chapterImage.crop.takeIf { chapterUrl != null }
            return remember(url, pending, chapterUrl, crop) {
                CardImageUrl(url, pending, isChapter = chapterUrl != null, crop = crop)
            }
        }

        /**
         * Whether [item]'s backdrop (for an episode, its season's or series') has text in it, such
         * as the title, if that is known yet (see [backdropHasText]). False when it can't be checked
         */
        fun cachedBackdropHasText(item: BaseItem): Boolean? {
            val analyzer = chapterImageAnalyzer ?: return false
            val url = backdropAnalysisUrl(item) ?: return false
            return analyzer.cachedHasTitleText(url)
        }

        /** Checks whether [item]'s backdrop has text in it; false when it can't be checked */
        suspend fun backdropHasText(item: BaseItem): Boolean {
            val analyzer = chapterImageAnalyzer ?: return false
            val url = backdropAnalysisUrl(item) ?: return false
            return analyzer.hasTitleText(url) ?: false
        }

        /** The address of the picture that is checked for title text (see [backdropHasText]) */
        fun backdropAnalysisUrl(item: BaseItem): String? =
            getItemImageUrl(item, ImageType.BACKDROP, fillWidth = ChapterImageAnalyzer.ANALYSIS_WIDTH)

        /**
         * The backdrop shown behind pages. It covers at most about 60% of the screen's width (see
         * FluidLayout.backdropImageWidth), so it is fetched at that size rather than full size,
         * which makes it quicker to download, decode and bake. The screensaver shows backdrops
         * full screen, so it keeps using [getItemImageUrl]
         */
        fun getPageBackdropUrl(
            item: BaseItem,
            episodeOwnPicture: Boolean = false,
        ): String? =
            if (item.type == BaseItemKind.GENRE) {
                item.imageUrlOverride
            } else if (episodeOwnPicture &&
                item.type == BaseItemKind.EPISODE &&
                item.data.imageTags?.get(ImageType.PRIMARY) != null &&
                !item.cardShowsOwnStill
            ) {
                // In rows under a page heading an episode's card shows its season's backdrop, so the
                // page shows the episode's own picture. A partly watched or new episode's card shows
                // its own picture, so the page shows its season's backdrop
                getItemImageUrl(
                    itemId = item.id,
                    imageType = ImageType.PRIMARY,
                    fillWidth = pageBackdropWidth,
                    tag = item.data.imageTags?.get(ImageType.PRIMARY),
                )
            } else {
                getItemImageUrl(item, ImageType.BACKDROP, fillWidth = pageBackdropWidth)
            }

        // A little over the largest share of the screen the image can cover, rounded up to a
        // multiple of 100 so screens of nearly the same size share the server's resized copies
        private val pageBackdropWidth: Int by lazy {
            val screenWidth = Resources.getSystem().displayMetrics.widthPixels
            ceil(screenWidth * PAGE_BACKDROP_SHARE / 100.0).toInt() * 100
        }

        companion object {
            private const val QUALITY = 96

            // Width logos are fetched at to read their text
            private const val LOGO_CHECK_WIDTH = 600

            // Bars on neighbouring chapter images count as the same within this share of the
            // height (a guess)
            private const val SAME_BARS_TOLERANCE = 0.015f

            // Share of the screen's width the page backdrop is fetched at
            private const val PAGE_BACKDROP_SHARE = 0.65
        }
    }

/**
 * A card's image URL, see [ImageUrlService.rememberCardImageUrl]
 */
@Immutable
data class CardImageUrl(
    val url: String?,
    val pending: Boolean,
    // The URL is a chapter image rather than the item's own image
    val isChapter: Boolean = false,
    // Black bars to cut away, see ChapterImageAnalyzer
    val crop: VerticalCrop? = null,
)

/**
 * A chapter image to show, see [ImageUrlService.rememberStoppedInChapterImage]
 *
 * @param pending not known yet
 * @param url the image, or null to show none (no chapter image there, or it shows text)
 * @param crop black bars to cut away, see [com.github.damontecres.wholphin.ui.cards.VerticalCropTransformation]
 */
@Immutable
data class ChapterImageState(
    val pending: Boolean,
    val url: String?,
    val crop: VerticalCrop? = null,
) {
    companion object {
        val PENDING = ChapterImageState(pending = true, url = null)
        val NONE = ChapterImageState(pending = false, url = null)
    }
}
