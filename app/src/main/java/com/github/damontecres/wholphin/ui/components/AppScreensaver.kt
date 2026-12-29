package com.github.damontecres.wholphin.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.datastore.core.DataStore
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImage
import coil3.compose.useExistingImageAsPlaceholder
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.request.transitionFactory
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.preferences.AppPreferences
import com.github.damontecres.wholphin.services.ScreensaverService
import com.github.damontecres.wholphin.ui.CrossFadeFactory
import com.github.damontecres.wholphin.ui.nav.BackdropLayouts
import com.github.damontecres.wholphin.ui.nav.BackdropLooks
import com.github.damontecres.wholphin.ui.nav.BackdropVignettes
import com.github.damontecres.wholphin.ui.nav.FillRule
import com.github.damontecres.wholphin.ui.nav.FilmGrain
import com.github.damontecres.wholphin.ui.nav.TOP_SCRIM_ALPHA
import com.github.damontecres.wholphin.ui.nav.TOP_SCRIM_END_FRACTION
import com.github.damontecres.wholphin.ui.nav.drawVignette
import com.github.damontecres.wholphin.ui.nav.forFlatEdge
import com.github.damontecres.wholphin.ui.nav.hasFlatEdge
import com.github.damontecres.wholphin.ui.nav.rememberBackdropRecipe
import com.github.damontecres.wholphin.ui.theme.Spacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@HiltViewModel
class ScreensaverViewModel
    @Inject
    constructor(
        private val screensaverService: ScreensaverService,
        val preferencesDataStore: DataStore<AppPreferences>,
    ) : ViewModel() {
        val currentItem = screensaverService.createItemFlow(viewModelScope)
    }

sealed interface ScreensaverItem {
    data class Error(
        val exception: Exception,
    ) : ScreensaverItem

    data object Empty : ScreensaverItem

    data class CurrentItem(
        val item: BaseItem,
        val backdropUrl: String,
        val logoUrl: String?,
        val title: String,
        // Shown instead of the plain backdrop on wide screens, when the server has made it
        val middle: MiddleBackdrop? = null,
    ) : ScreensaverItem
}

@Composable
fun AppScreensaver(
    prefs: AppPreferences,
    modifier: Modifier = Modifier,
    viewModel: ScreensaverViewModel = hiltViewModel(),
) {
    val currentItem by viewModel.currentItem.collectAsState(null)
    AppScreensaverContent(
        currentItem = currentItem,
        showClock = prefs.interfacePreferences.screensaverPreference.showClock,
        duration = prefs.interfacePreferences.screensaverPreference.duration.milliseconds,
        animate = prefs.interfacePreferences.screensaverPreference.animate,
        modifier = modifier,
    )
}

@OptIn(ExperimentalCoilApi::class)
@Composable
fun AppScreensaverContent(
    currentItem: ScreensaverItem?,
    showClock: Boolean,
    duration: Duration,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    // Whether what is shown has a flat edge or stands on one colour, for the vignettes
    var flatEdge by remember { mutableStateOf(false) }
    Box(
        modifier
            .background(Color.Black),
    ) {
        val infiniteTransition = rememberInfiniteTransition()
        val scale by infiniteTransition.animateFloat(
            1f,
            if (animate) 1.1f else 1f,
            infiniteRepeatable(
                tween(
                    durationMillis = duration.inWholeMilliseconds.toInt(),
                    delayMillis = 500,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
        )
        when (currentItem) {
            ScreensaverItem.Empty -> {
                ScreensaverPlaceholder(
                    text = stringResource(R.string.no_results),
                    duration = duration,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            is ScreensaverItem.Error -> {
                ScreensaverPlaceholder(
                    text = "Error connecting to Jellyfin server",
                    duration = duration,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            null,
            is ScreensaverItem.CurrentItem,
            -> {
                val scene = rememberMiddleScene(currentItem?.middle)
                // The plain backdrop stays as it was while a finished one is shown over it
                val plain = remember { arrayOfNulls<String>(1) }
                if (currentItem?.middle == null || scene.failed) plain[0] = currentItem?.backdropUrl
                val plainUrl = plain[0]
                AsyncImage(
                    model =
                        ImageRequest
                            .Builder(LocalContext.current)
                            .data(plainUrl)
                            // Measures the picture where the logo sits, for the logo's contrast
                            .apply {
                                plainUrl?.let { transformations(CornerLogo.measureBackdrop(it)) }
                            }.transitionFactory(CrossFadeFactory(2000.milliseconds))
                            .useExistingImageAsPlaceholder(true)
                            .build(),
                    contentDescription = null,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            },
                )

                // The finished picture comes with the server's answer. A plain backdrop is only
                // looked at when a vignette of the screensaver is fainter with a flat edge
                val recipe = rememberBackdropRecipe()
                val middleScene = scene.shown
                val fainter =
                    (recipe?.vignettes ?: BackdropVignettes.DEFAULT)
                        .of(BackdropLayouts.SCREENSAVER)
                        .any { it.flatEdgeOpacity < 1f }
                val context = LocalContext.current
                LaunchedEffect(middleScene, plainUrl, fainter, recipe) {
                    flatEdge = middleScene?.flatEdge
                        ?: (
                            fainter && plainUrl != null &&
                                hasFlatEdge(
                                    context,
                                    plainUrl,
                                    recipe?.flatEdgeStrip ?: (3f / 1920f),
                                    recipe?.flatEdgeTolerance ?: 8f,
                                    recipe?.flatEdgeDarkLevel ?: 40f,
                                    recipe?.flatEdgeDarkTolerance ?: 3f,
                                    recipe?.fill ?: FillRule(),
                                )
                        )
                }

                MiddleBackdropScene(
                    scene = scene.shown,
                    crossfade = 2000.milliseconds,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            },
                )

                // The same grain as on the app's backdrops, not scaled along with the picture
                val grain =
                    animateFloatAsState(
                        targetValue = if (scene.shown != null) 1f else 0f,
                        animationSpec = tween(2000),
                        label = "screensaver_grain",
                    )
                if (scene.shown != null || grain.value > 0f) {
                    val grainLook =
                        (rememberBackdropRecipe()?.looks ?: BackdropLooks()).of(BackdropLayouts.SCREENSAVER).grain
                    FilmGrain(picture = scene.shown?.url, strength = { grain.value }, grain = grainLook)
                }

                var logoError by remember(currentItem) { mutableStateOf(false) }
                if (!logoError) {
                    // Same placement, size and fade as the logo in the paused player
                    CornerLogo(
                        logoUrl = currentItem?.logoUrl,
                        backdropUrl = scene.shown?.url ?: currentItem?.backdropUrl,
                        onError = { logoError = true },
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(Spacing.xxl)
                                .fillMaxWidth(.5f)
                                .fillMaxHeight(.3f),
                    ) {
                        Text(
                            text = currentItem?.title ?: "",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.displaySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart),
                        )
                    }
                }
            }
        }

        // The recipe's vignettes for the screensaver, over the picture
        val vignettes =
            (rememberBackdropRecipe()?.vignettes ?: BackdropVignettes.DEFAULT)
                .of(BackdropLayouts.SCREENSAVER)
                .forFlatEdge(flatEdge)
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Canvas(Modifier.fillMaxSize()) {
            vignettes.forEach { drawVignette(it, size, Offset.Zero, isRtl) }
            if (showClock) {
                // Add scrim to make clock more readable
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            colorStops =
                                arrayOf(
                                    0f to Color.Black.copy(alpha = TOP_SCRIM_ALPHA),
                                    TOP_SCRIM_END_FRACTION to Color.Transparent,
                                ),
                        ),
                    blendMode = BlendMode.Multiply,
                )
            }
        }
        if (showClock) {
            TimeDisplay()
        }
    }
}

@Composable
fun ScreensaverPlaceholder(
    text: String,
    duration: Duration,
    modifier: Modifier = Modifier,
) {
    var alignment by remember { mutableStateOf(Alignment.BottomStart) }
    val alignments =
        remember(alignment) {
            mutableListOf(
                Alignment.TopStart,
                Alignment.TopCenter,
                Alignment.TopEnd,
                Alignment.CenterStart,
                Alignment.Center,
                Alignment.CenterEnd,
                Alignment.BottomStart,
                Alignment.BottomCenter,
                Alignment.BottomEnd,
            ).apply { remove(alignment) }
        }
    LaunchedEffect(Unit) {
        while (true) {
            delay(duration)
            alignment = alignments.random()
        }
    }
    AnimatedContent(
        targetState = alignment,
        label = "alignment animation",
        transitionSpec = {
            fadeIn(animationSpec = tween(500, delayMillis = 100))
                .togetherWith(fadeOut(animationSpec = tween(500, 100)))
        },
        modifier = modifier,
    ) { align ->
        Box(Modifier.fillMaxSize()) {
            Text(
                text = text,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.error,
                modifier =
                    Modifier
                        .align(align)
                        .padding(Spacing.xxl),
            )
        }
    }
}
