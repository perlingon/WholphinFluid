package com.github.damontecres.wholphin.ui.playback

import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.children
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPresentationState
import androidx.tv.material3.MaterialTheme
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.TrackIndex
import com.github.damontecres.wholphin.mpv.MpvPlayer
import com.github.damontecres.wholphin.preferences.AssPlaybackMode
import com.github.damontecres.wholphin.preferences.DpadSeekMode
import com.github.damontecres.wholphin.preferences.PlayerBackend
import com.github.damontecres.wholphin.preferences.SubtitlePreferences
import com.github.damontecres.wholphin.preferences.UserPreferences
import com.github.damontecres.wholphin.preferences.skipBackOnResume
import com.github.damontecres.wholphin.services.MemoryTrimmer
import com.github.damontecres.wholphin.ui.AppColors
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.components.BasicDialog
import com.github.damontecres.wholphin.ui.components.ErrorMessage
import com.github.damontecres.wholphin.ui.components.LoadingPage
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.playback.overlay.DpadSeekOverlay
import com.github.damontecres.wholphin.ui.playback.overlay.PauseIndicator
import com.github.damontecres.wholphin.ui.playback.overlay.PlaybackAction
import com.github.damontecres.wholphin.ui.playback.overlay.PlaybackOverlay
import com.github.damontecres.wholphin.ui.playback.overlay.SkipIndicator
import com.github.damontecres.wholphin.ui.playback.overlay.SkipSegmentButton
import com.github.damontecres.wholphin.ui.playback.overlay.rememberSeekBarState
import com.github.damontecres.wholphin.ui.preferences.subtitle.SubtitleSettings.applyTo
import com.github.damontecres.wholphin.ui.preferences.subtitle.SubtitleSettings.media3Override
import com.github.damontecres.wholphin.ui.preferences.subtitle.SubtitleSettings.setSubtitleCues
import com.github.damontecres.wholphin.ui.seasonEpisode
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import com.github.damontecres.wholphin.util.ExceptionHandler
import com.github.damontecres.wholphin.util.ExoSubtitleDelay
import com.github.damontecres.wholphin.util.LoadingState
import com.github.damontecres.wholphin.util.stripEmbeddedFormatting
import io.github.peerless2012.ass.media.widget.AssSubtitleView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.extensions.ticks
import timber.log.Timber
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The actual playback page which shows media & playback controls
 */
@OptIn(UnstableApi::class)
@Composable
fun PlaybackPage(
    preferences: UserPreferences,
    destination: Destination,
    modifier: Modifier = Modifier,
    viewModel: PlaybackViewModel =
        hiltViewModel<PlaybackViewModel, PlaybackViewModel.Factory>(
            creationCallback = { it.create(destination) },
        ),
) {
    LifecycleStartEffect(destination) {
        onStopOrDispose {
            viewModel.release()
        }
    }
    // While the player is open, background picture work is paused and picture memory trimmed
    val appContext = LocalContext.current.applicationContext
    DisposableEffect(Unit) {
        MemoryTrimmer.enterPlayback(appContext)
        onDispose { MemoryTrimmer.exitPlayback() }
    }
    val state by viewModel.state.collectAsState()
    when (val st = state.loading) {
        is LoadingState.Error -> {
            ErrorMessage(st, modifier)
        }

        LoadingState.Pending,
        LoadingState.Loading,
        -> {
            LoadingPage(modifier.background(Color.Black))
        }

        LoadingState.Success -> {
            val playerState by viewModel.currentPlayer.collectAsState()
            PlaybackPageContent(
                playerInstance = playerState!!,
                preferences = preferences,
                destination = destination,
                viewModel = viewModel,
                modifier = modifier,
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun PlaybackPageContent(
    playerInstance: PlayerInstance,
    preferences: UserPreferences,
    destination: Destination,
    modifier: Modifier = Modifier,
    viewModel: PlaybackViewModel,
) {
    val state by viewModel.state.collectAsState()
    val subtitleSearchState by viewModel.subtitleSearchState.collectAsState()
    val player = playerInstance.player
    val playerBackend = playerInstance.backend

    val prefs = preferences.appPreferences.playbackPreferences
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    LaunchedEffect(density) { viewModel.updateDensity(density) }
    val userDto by viewModel.currentUserDto.collectAsState()

    var showDebugInfo by remember { mutableStateOf(prefs.showDebugInfo) }

    var playbackDialog by remember { mutableStateOf<PlaybackDialogType?>(null) }

    // Kodi-style zoom / pixel ratio / shift. ExoPlayer only: MPV handles aspect itself.
    val videoAdjustEnabled = player !is MpvPlayer
    val context = LocalContext.current
    val videoTransformStore = remember(context) { VideoTransformStore(context) }
    val currentMediaId = rememberCurrentMediaId(player)
    // Episodes without their own size inherit the series' latest one
    val currentSeasonId =
        remember(currentMediaId, state.episodeSeason, state.seriesEpisodes) {
            state.episodeSeason?.takeIf { it.first == currentMediaId }?.second
                ?: state.seriesEpisodes
                    .firstOrNull { it.id.toString() == currentMediaId }
                    ?.data
                    ?.seasonId
                    ?.toString()
        }
    val currentSeriesId =
        remember(currentMediaId, state.currentPlayback, state.seriesEpisodes) {
            (
                state.currentPlayback?.item?.takeIf { it.id.toString() == currentMediaId }
                    ?: state.seriesEpisodes.firstOrNull { it.id.toString() == currentMediaId }
            )?.data?.seriesId?.toString()
        }
    // Size mode and adjustment remembered for this item (or inherited, for an episode)
    var videoSize by remember(playerBackend, currentMediaId, currentSeriesId, currentSeasonId) {
        mutableStateOf(
            if (playerBackend == PlayerBackend.MPV) {
                VideoSizeSetting(ContentScale.FillBounds)
            } else {
                videoTransformStore.get(currentMediaId, currentSeriesId, currentSeasonId)
            },
        )
    }
    val contentScale = videoSize.scale ?: prefs.globalContentScale.scale
    val videoTransform = videoSize.transform

    fun saveVideoSize(setting: VideoSizeSetting) {
        videoSize = setting
        videoTransformStore.put(currentMediaId, setting, currentSeriesId)
    }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    LaunchedEffect(playbackSpeed) { player.setPlaybackSpeed(playbackSpeed) }

    LaunchedEffect(state.currentPlayback?.subtitleDelay) {
        val subtitleDelay = state.currentPlayback?.subtitleDelay ?: Duration.ZERO
        (player as? MpvPlayer)?.subtitleDelay = subtitleDelay
        ExoSubtitleDelay.delayUs = subtitleDelay.inWholeMicroseconds
    }
    // Don't carry the delay over to the next video played with another player
    DisposableEffect(Unit) { onDispose { ExoSubtitleDelay.delayUs = 0L } }

    var editingSubtitleStyle by remember { mutableStateOf<SubtitlePreferences?>(null) }
    val presentationState = rememberPresentationState(player, false)
    // The picture area is the width of the video as it is shown right now (content scale, zoom and
    // pixel ratio included). Overlays, menus and subtitles stay inside it and follow it continuously
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    // Narrowest the overlay gets, so the controls still fit for a very narrow picture
    val minPictureWidth = 640.dp
    val pictureWidth =
        displayedPictureWidth(
            videoSize = presentationState.videoSizeDp,
            screenWidth = screenWidthDp,
            screenHeight = screenHeightDp,
            contentScale = contentScale,
            transform = if (videoAdjustEnabled && state.nextUp == null) videoTransform else VideoTransform.IDENTITY,
            minWidth = minPictureWidth,
        ) ?: FluidLayout.videoWidth()
    val pictureSideInset = pictureSideInset(screenWidthDp, pictureWidth)
    val playbackState by rememberPlayerState(player)
    var showBuffering by remember { mutableStateOf(false) }
    LaunchedEffect(playbackState) {
        if (playbackState == PlayerState.BUFFERING) {
            // Delay before showing the loading indicator
            // So if buffering is quick, the UI won't flash
            delay(250)
            showBuffering = true
        } else {
            showBuffering = false
        }
    }
    val scaledModifier =
        Modifier
            .resizeWithContentScale(contentScale, presentationState.videoSizeDp)
            .videoTransform(
                // Skip while the player is shrunk for "next up", so it can't spill over the UI
                if (videoAdjustEnabled && state.nextUp == null) videoTransform else VideoTransform.IDENTITY,
            )
    val focusRequester = remember { FocusRequester() }
    val playPauseState = rememberPlayPauseButtonState(player)
    val seekBarState = rememberSeekBarState(player, scope)

    LaunchedEffect(Unit) {
        focusRequester.tryRequestFocus()
    }
    val controllerViewState = remember { viewModel.controllerViewState }

    var skipIndicatorDuration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(controllerViewState.controlsVisible) {
        // If controller shows/hides, immediately cancel the skip indicator
        skipIndicatorDuration = 0L
    }
    var skipPosition by remember { mutableLongStateOf(0L) }
    // Where d-pad seeking started, for the ghost marker and the total jump
    var dpadSeekOriginMs by remember { mutableLongStateOf(0L) }
    // Counts Back presses during d-pad seeking, so the overlay stays up a while after one
    var dpadSeekBackPresses by remember { mutableIntStateOf(0) }
    val onDpadSeekBack: () -> Unit = {
        if (skipPosition != dpadSeekOriginMs) {
            skipPosition = dpadSeekOriginMs
            seekBarState.onValueChange(skipPosition)
            dpadSeekBackPresses++
        } else {
            skipIndicatorDuration = 0L
        }
    }
    val updateSkipIndicator = { delta: Long ->
        if ((skipIndicatorDuration > 0 && delta < 0) || (skipIndicatorDuration < 0 && delta > 0)) {
            skipIndicatorDuration = 0
        }
        skipIndicatorDuration += delta
        skipPosition = player.currentPosition
    }
    val onDpadSeek: (Long) -> Unit = { deltaMs ->
        if (skipIndicatorDuration == 0L) {
            skipPosition = player.currentPosition
            dpadSeekOriginMs = player.currentPosition
        }
        if ((skipIndicatorDuration > 0 && deltaMs < 0) ||
            (skipIndicatorDuration < 0 && deltaMs > 0)
        ) {
            skipIndicatorDuration = 0L
        }
        skipIndicatorDuration += deltaMs
        skipPosition =
            (skipPosition + deltaMs).coerceIn(
                minimumValue = 0L,
                maximumValue = player.duration.coerceAtLeast(0L),
            )
        seekBarState.onValueChange(skipPosition)
    }
    val keyHandler =
        remember(preferences) {
            PlaybackKeyHandler(
                player = player,
                controlsEnabled = state.nextUp == null,
                skipWithLeftRight = true,
                seekForward = preferences.appPreferences.playbackPreferences.skipForwardMs.milliseconds,
                seekBack = preferences.appPreferences.playbackPreferences.skipBackMs.milliseconds,
                getDurationMs = { player.duration.coerceAtLeast(0L) },
                controllerViewState = controllerViewState,
                updateSkipIndicator = updateSkipIndicator,
                clearSkipIndicator = { skipIndicatorDuration = 0 },
                skipBackOnResume = preferences.appPreferences.playbackPreferences.skipBackOnResume,
                onInteraction = viewModel::reportInteraction,
                oneClickPause = preferences.appPreferences.playbackPreferences.oneClickPause,
                onStop = {
                    player.stop()
                    viewModel.navigationManager.goBack()
                },
                onPlaybackDialogTypeClick = { playbackDialog = it },
                isDpadSeekVisible = {
                    prefs.dpadSeekMode == DpadSeekMode.SEEKBAR_TRICKPLAY && skipIndicatorDuration != 0L
                },
                onDpadSeek = onDpadSeek,
                onDpadSeekBack = onDpadSeekBack,
                dpadSeekMode = prefs.dpadSeekMode,
                onSeekToNext = viewModel::playNextUp,
                onPSeekToPrevious = viewModel::playPrevious,
            )
        }

    val onPlaybackActionClick: (PlaybackAction) -> Unit = {
        when (it) {
            is PlaybackAction.PlaybackSpeed -> {
                playbackSpeed = it.value
            }

            is PlaybackAction.Scale -> {
                saveVideoSize(videoSize.copy(scale = it.scale))
            }

            PlaybackAction.ShowDebug -> {
                showDebugInfo = !showDebugInfo
            }

            PlaybackAction.ShowPlaylist -> {
                TODO()
            }

            PlaybackAction.ShowVideoFilterDialog -> {
                TODO()
            }

            is PlaybackAction.ToggleAudio -> {
                viewModel.changeAudioStream(it.index)
            }

            is PlaybackAction.ToggleCaptions -> {
                viewModel.changeSubtitleStream(it.index)
            }

            PlaybackAction.SearchCaptions -> {
                controllerViewState.hideControls()
                viewModel.searchForSubtitles()
            }

            PlaybackAction.Next -> {
                // TODO focus is lost
                viewModel.playNextUp()
            }

            PlaybackAction.Previous -> {
                val pos = player.currentPosition
                if (pos < player.maxSeekToPreviousPosition && state.hasPrevious) {
                    viewModel.playPrevious()
                } else {
                    player.seekToPrevious()
                }
            }

            is PlaybackAction.ChangeBitrate -> {
                viewModel.changeMaxBitrate(it.maxBitrate)
            }
        }
    }

    val showSegment =
        state.currentSegment?.interacted == false &&
            state.nextUp == null && !controllerViewState.controlsVisible && skipIndicatorDuration == 0L
    BackHandler(showSegment) {
        viewModel.updateSegment(state.currentSegment?.segment?.id, true)
    }

    val nextUpBackground by animateColorAsState(
        if (state.nextUp == null) Color.Black else MaterialTheme.colorScheme.background,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "next up background",
    )
    Box(
        modifier.background(nextUpBackground),
    ) {
        // "Next up": the video shrinks towards the top left and the next episode goes in a column to
        // its right, both inside the picture area. Tuning values, local so Live Edit picks up changes
        val nextUpMargin = Spacing.xxl + Spacing.sm // Around the video and the column, e.g. 48, 56, 64 dp
        val nextUpGap = Spacing.xxl // Between the video and the column, e.g. 32, 48 dp
        // Lower than the column, so the video's top lines up with the thumbnail's, e.g. 0, 32, 48, 64 dp
        val nextUpVideoDrop = Spacing.xxl
        val nextUpColumnWidth = pictureWidth * .275f // e.g. .25f (narrower, larger video), .3f
        val nextUpVideoWidth = pictureWidth - nextUpMargin * 2 - nextUpGap - nextUpColumnWidth
        // As tall as the video is at that width, so its top edge lines up with the column
        val videoAspect =
            presentationState.videoSizeDp
                ?.takeIf { it.width > 0f && it.height > 0f }
                ?.let { it.width / it.height }
                ?: 0f
        val nextUpVideoHeight = nextUpVideoWidth / maxOf(videoAspect, pictureWidth / screenHeightDp)
        val nextUpProgress by animateFloatAsState(
            if (state.nextUp == null) 0f else 1f,
            animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
            label = "next up video",
        )
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = lerp(0.dp, pictureSideInset + nextUpMargin, nextUpProgress),
                        top = lerp(0.dp, nextUpMargin + nextUpVideoDrop, nextUpProgress),
                    ).size(
                        width = lerp(screenWidthDp, nextUpVideoWidth, nextUpProgress),
                        height = lerp(screenHeightDp, nextUpVideoHeight, nextUpProgress),
                    ).onKeyEvent(keyHandler::onKeyEvent)
                    .focusRequester(focusRequester)
                    .focusable(),
        ) {
            var playerSurfaceSize by remember { mutableStateOf(IntSize.Zero) }
            PlayerSurface(
                player = player,
                surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                modifier =
                    scaledModifier.onSizeChanged {
                        playerSurfaceSize = it
                    },
            )
            if (presentationState.coverSurface) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color.Black),
                ) {
                    LoadingPage(focusEnabled = false)
                }
            } else {
                AnimatedVisibility(
                    visible = showBuffering,
                    enter = fadeIn(tween(easing = LinearEasing)),
                    exit = fadeOut(tween(easing = LinearEasing)),
                    modifier = Modifier.matchParentSize(),
                ) {
                    LoadingPage(
                        focusEnabled = false,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(AppColors.TransparentBlack25),
                    )
                }
            }

            AnimatedVisibility(
                visible =
                    !controllerViewState.controlsVisible &&
                        skipIndicatorDuration != 0L &&
                        prefs.dpadSeekMode == DpadSeekMode.SEEKBAR_TRICKPLAY,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    DpadSeekOverlay(
                        player = player,
                        seekPositionMs = skipPosition,
                        trickplayInfo = state.currentMediaInfo.trickPlayInfo,
                        trickplayUrlFor = viewModel::getTrickplayUrl,
                        seekOriginMs = dpadSeekOriginMs,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = Spacing.md)
                                .widthIn(max = FluidLayout.videoWidth())
                                .fillMaxWidth(.95f),
                    )
                }
                // Clear the overlay after a delay
                LaunchedEffect(skipIndicatorDuration, dpadSeekBackPresses) {
                    delay(1.5.seconds)
                    skipIndicatorDuration = 0L
                }
            }

            // If D-pad skipping, show the amount skipped in an animation
            if (!controllerViewState.controlsVisible && skipIndicatorDuration != 0L &&
                prefs.dpadSeekMode != DpadSeekMode.SEEKBAR_TRICKPLAY
            ) {
                // Skip time mode: show seek distance indicator
                SkipIndicator(
                    durationMs = skipIndicatorDuration,
                    onFinish = {
                        skipIndicatorDuration = 0L
                    },
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 72.dp),
                )
                // Show a small progress bar along the bottom of the screen
                if (prefs.dpadSeekMode == DpadSeekMode.SEEKBAR_MINIMAL) {
                    val percent = skipPosition.toFloat() / player.duration.toFloat()
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .background(MaterialTheme.colorScheme.border)
                                        .clip(RectangleShape)
                                        .height(3.dp)
                                        .fillMaxWidth(percent),
                            )
                        }
                    }
                }
            }

            val controlsVisible =
                remember(controllerViewState.controlsVisible, playbackDialog, subtitleSearchState) {
                    controllerViewState.controlsVisible ||
                        playbackDialog != null ||
                        subtitleSearchState.status != SubtitleSearchStatus.Inactive
                }
            if (!controlsVisible && skipIndicatorDuration == 0L) {
                PauseIndicator(
                    player = player,
                    modifier =
                        Modifier
                            .align(Alignment.Center),
                )
            }

            // The playback controls
            // How much of the bottom of the screen the controls / seek preview cover, for the subtitles
            var overlayCoveredHeight by remember { mutableStateOf(0.dp) }

            // The size-mode button in the controls (ExoPlayer only)
            val sizeCycle =
                remember(contentScale, videoAdjustEnabled, videoSize, currentMediaId, currentSeriesId) {
                    if (videoAdjustEnabled) {
                        VideoSizeCycle(contentScale) {
                            saveVideoSize(videoSize.copy(scale = nextVideoSize(contentScale)))
                        }
                    } else {
                        null
                    }
                }
            CompositionLocalProvider(LocalVideoSizeCycle provides sizeCycle) {
                PlaybackOverlay(
                    modifier =
                        Modifier
                            .padding(WindowInsets.systemBars.asPaddingValues())
                            .fillMaxSize()
                            .background(Color.Transparent),
                    item = state.currentPlayback?.item,
                    player = player,
                    controllerViewState = controllerViewState,
                    showPlay = playPauseState.showPlay,
                    editingSubtitleStyle = editingSubtitleStyle != null,
                    showingNextUp = state.nextUp != null,
                    previousEnabled = true,
                    nextEnabled = state.hasNext,
                    seekEnabled = true,
                    seekForward = preferences.appPreferences.playbackPreferences.skipForwardMs.milliseconds,
                    seekBack = preferences.appPreferences.playbackPreferences.skipBackMs.milliseconds,
                    skipBackOnResume = preferences.appPreferences.playbackPreferences.skipBackOnResume,
                    onPlaybackActionClick = onPlaybackActionClick,
                    onClickPlaybackDialogType = { playbackDialog = it },
                    onSeekBarChange = seekBarState::onValueChange,
                    showDebugInfo = showDebugInfo,
                    currentPlayback = state.currentPlayback,
                    chapters = state.currentMediaInfo.chapters,
                    trickplayInfo = state.currentMediaInfo.trickPlayInfo,
                    trickplayUrlFor = viewModel::getTrickplayUrl,
                    queue = remember(state.playlistIndex, state.playlist) { state.upcomingItems },
                    seriesEnded = state.seriesEnded,
                    seriesEpisodes = state.seriesEpisodes,
                    onClickEpisode = viewModel::playEpisode,
                    subtitleLabel =
                        state.currentPlayback?.subtitleIndex.let { index ->
                            when {
                                index != null && index >= 0 -> {
                                    trackLabel(state.currentMediaInfo.subtitleStreams, index)
                                }

                                index == TrackIndex.ONLY_FORCED -> {
                                    stringResource(R.string.only_forced_subtitles)
                                }

                                else -> {
                                    null
                                }
                            } ?: stringResource(R.string.subtitles_off)
                        },
                    audioLabel =
                        state.currentPlayback
                            ?.audioIndex
                            ?.let { trackLabel(state.currentMediaInfo.audioStreams, it) }
                            ?: stringResource(R.string.audio),
                    onBack = {
                        player.stop()
                        viewModel.navigationManager.goBack()
                    },
                    onClickPlaylist = viewModel::playItemInPlaylist,
                    currentSegment = state.currentSegment?.segment,
                    showClock = preferences.appPreferences.interfacePreferences.showClock,
                    analyticsState = state.analyticsState,
                    pictureWidth = pictureWidth,
                    onCoveredHeightChange = { overlayCoveredHeight = it },
                )
            }

            var subtitleStyleAppliedForHdr by remember { mutableStateOf(state.currentMediaInfo.videoStream?.hdr == true) }
            // Set by the subtitle style panel while it is open, so changes show without waiting for the saved preferences
            val liveSubtitleStyle = editingSubtitleStyle
            val subtitleSettings =
                remember(state.currentMediaInfo, preferences.appPreferences.interfacePreferences, liveSubtitleStyle) {
                    Timber.v("subtitle choice: ${state.currentMediaInfo.videoStream?.hdr}")
                    val useSeparate =
                        preferences.appPreferences.interfacePreferences.subtitlesPreferences.useSeparateHdr
                    if (liveSubtitleStyle != null) {
                        liveSubtitleStyle
                    } else if (useSeparate && state.currentMediaInfo.videoStream?.hdr == true) {
                        preferences.appPreferences.interfacePreferences.hdrSubtitlesPreferences
                    } else {
                        preferences.appPreferences.interfacePreferences.subtitlesPreferences
                    }
                }
            val subtitleImageOpacity =
                remember(subtitleSettings) { subtitleSettings.imageSubtitleOpacity / 100f }
            val subtitleCues =
                remember(state.subtitleCues, subtitleSettings) {
                    state.subtitleCues.stripEmbeddedFormatting(
                        colors = subtitleSettings.ignoreEmbeddedColors,
                        styles = subtitleSettings.ignoreEmbeddedStyles,
                    )
                }

            // Subtitles
            val subtitleMaxSize by animateFloatAsState(if (controllerViewState.controlsVisible) .7f else 1f)
            // While the controls show, the subtitles sit just above the controls, or above the seek
            // preview when it is up. Tuning value, kept local so Live Edit picks up changes:
            // space between the lowest subtitle line and the top of the controls / preview
            val subtitleGapAboveControls = Spacing.md
            val screenHeight = LocalConfiguration.current.screenHeightDp.dp
            val subtitleLift by animateDpAsState(
                if (controllerViewState.controlsVisible && overlayCoveredHeight > 0.dp) {
                    // The view is subtitleMaxSize of the screen tall and keeps its own bottom margin;
                    // move it so that margin ends at the top of the controls + the gap
                    val viewHeight = screenHeight * subtitleMaxSize
                    val cueBottom = viewHeight * (1f - subtitleSettings.margin / 100f)
                    cueBottom - (screenHeight - overlayCoveredHeight - subtitleGapAboveControls)
                } else {
                    0.dp
                },
                label = "subtitle lift",
            )
            val isImageSubtitles =
                remember(state.subtitleCues) { state.subtitleCues.firstOrNull()?.bitmap != null }

            // Last style given to the SubtitleView, so changes made during playback are applied right away
            val appliedSubtitleSettings = remember { AtomicReference<SubtitlePreferences?>(null) }
            LaunchedEffect(subtitleSettings) {
                viewModel.applySubtitleStyleToMpv(subtitleSettings, density)
            }

            // Reset cueCount when density changes to force re-applying subtitle style
            var cueCount by remember(density) { mutableIntStateOf(0) }

            val subtitleVisible =
                skipIndicatorDuration == 0L &&
                    state.currentPlayback?.subtitleIndexEnabled == true &&
                    !presentationState.coverSurface

            // The subtitles fade away while paused, except while their style is being changed
            val subtitlePauseAlpha by animateFloatAsState(
                if (playPauseState.showPlay && editingSubtitleStyle == null) 0f else 1f,
                animationSpec = tween(durationMillis = 300),
                label = "subtitle pause fade",
            )

            AndroidView(
                factory = { context ->
                    SubtitleView(context).apply {
                        subtitleSettings.applyTo(this)
                        playerInstance.assHandler?.let { assHandler ->
                            if (prefs.overrides.assPlaybackMode == AssPlaybackMode.ASS_LIBASS) {
                                Timber.v("Adding AssSubtitleView")
                                addView(
                                    AssSubtitleView(context, assHandler).apply {
                                        layoutParams =
                                            FrameLayout
                                                .LayoutParams(
                                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                                ).apply { gravity = Gravity.CENTER }
                                    },
                                )
                            }
                        }
                    }
                },
                update = { subtitleView ->
                    if (subtitleStyleAppliedForHdr != state.currentMediaInfo.videoStream?.hdr) {
                        // If the media has switched between SDR & HDR, reapply subtitle settings
                        Timber.v("Switching SDR/HDR, reapplying subtitle style")
                        subtitleSettings.applyTo(subtitleView)
                    }
                    if (appliedSubtitleSettings.get() != subtitleSettings) {
                        // The style was changed, e.g. from the subtitle style panel during playback
                        subtitleSettings.applyTo(subtitleView)
                        subtitleSettings.media3Override(density).apply(subtitleView)
                        appliedSubtitleSettings.set(subtitleSettings)
                    }
                    subtitleView.setSubtitleCues(subtitleCues)
                    if (state.subtitleCues.size > cueCount) {
                        Timber.i("Applying subtitle style to SubtitleView")
                        // The output creates a painter for each cue, so need to apply the changes when the number of cues increases
                        subtitleSettings.media3Override(density).apply(subtitleView)
                        cueCount = state.subtitleCues.size
                    }
                    subtitleView.children.firstOrNull { it is AssSubtitleView }?.let {
                        (it as? AssSubtitleView)?.apply {
                            val resized =
                                layoutParams.let { it.width != playerSurfaceSize.width || it.height != playerSurfaceSize.height }

                            if (resized && playerSurfaceSize.width > 0 && playerSurfaceSize.height > 0) {
                                Timber.v("Resizing AssSubtitleView: %s", playerSurfaceSize)
                                layoutParams =
                                    FrameLayout
                                        .LayoutParams(
                                            playerSurfaceSize.width,
                                            playerSurfaceSize.height,
                                        ).apply { gravity = Gravity.CENTER }
                            }
                        }
                    }
                },
                onReset = {
                    it.setSubtitleCues(null)
                },
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = pictureWidth)
                        .fillMaxSize(subtitleMaxSize)
                        .background(Color.Transparent)
                        .graphicsLayer {
                            translationY = -subtitleLift.toPx()
                            alpha =
                                if (!subtitleVisible) {
                                    0f
                                } else if (isImageSubtitles) {
                                    subtitleImageOpacity * subtitlePauseAlpha
                                } else {
                                    subtitlePauseAlpha
                                }
                        },
            )
        }

        // Ask to skip intros, etc button, kept over the picture (a 16:9 area, or wider for an ultrawide video)
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = pictureWidth)
                    .fillMaxWidth(),
        ) {
            AnimatedVisibility(
                showSegment,
                modifier =
                    Modifier
                        .padding(Spacing.xxl)
                        .align(Alignment.BottomEnd),
            ) {
                state.currentSegment?.let { segment ->
                    val focusRequester = remember { FocusRequester() }
                    LaunchedEffect(Unit) {
                        focusRequester.tryRequestFocus()
                        delay(10.seconds)
                        viewModel.updateSegment(segment.segment.id, true)
                    }
                    SkipSegmentButton(
                        type = segment.segment.type,
                        onClick = {
                            viewModel.updateSegment(segment.segment.id, false)
                        },
                        modifier = Modifier.focusRequester(focusRequester),
                    )
                }
            }
        }

        // Next up episode
        BackHandler(state.nextUp != null) {
            if (player.isPlaying) {
                scope.launch(ExceptionHandler()) {
                    viewModel.cancelUpNextEpisode()
                }
            } else {
                viewModel.navigationManager.goBack()
            }
        }
        AnimatedVisibility(
            state.nextUp != null,
            // Its parts come in one after another on their own (nextUpEntrance)
            enter = EnterTransition.None,
            exit = fadeOut(),
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = nextUpMargin, end = pictureSideInset + nextUpMargin)
                    .width(nextUpColumnWidth),
        ) {
            state.nextUp?.let {
                val askForBreak = remember { viewModel.shouldAskForBreak() }
                var autoPlayEnabled by remember { mutableStateOf(viewModel.shouldAutoPlayNextUp()) }
                var timeLeft by remember {
                    mutableLongStateOf(
                        preferences.appPreferences.playbackPreferences.autoPlayNextDelaySeconds,
                    )
                }
                BackHandler(timeLeft > 0 && autoPlayEnabled) {
                    timeLeft = -1
                    autoPlayEnabled = false
                }
                if (autoPlayEnabled) {
                    LaunchedEffect(Unit) {
                        if (timeLeft == 0L) {
                            viewModel.playNextUp()
                        } else {
                            while (timeLeft > 0) {
                                delay(1.seconds)
                                timeLeft--
                            }
                            if (timeLeft == 0L && autoPlayEnabled) {
                                viewModel.playNextUp()
                            }
                        }
                    }
                }
                val episodeTitle =
                    listOfNotNull(
                        it.data.seasonEpisode,
                        it.name,
                    ).joinToString(" - ")
                if (askForBreak) {
                    BreakQuestion(
                        title = episodeTitle,
                        imageUrl = LocalImageUrlService.current.rememberImageUrl(it),
                        runtime = it.data.runTimeTicks?.ticks,
                        isEpisode = it.type == BaseItemKind.EPISODE,
                        onContinue = {
                            viewModel.reportInteraction()
                            controllerViewState.hideControls()
                            viewModel.playNextUp()
                        },
                        onOneMore = {
                            controllerViewState.hideControls()
                            viewModel.playOneMore()
                        },
                        onStop = { viewModel.navigationManager.goBack() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    NextUpEpisode(
                        headline = nextUpHeadline(it, state.seriesEpisodes, state.seriesEnded),
                        title =
                        episodeTitle,
                        imageUrl = LocalImageUrlService.current.rememberImageUrl(it),
                        aspectRatio = it.aspectRatio ?: AspectRatios.WIDE,
                        onClick = {
                            viewModel.reportInteraction()
                            controllerViewState.hideControls()
                            viewModel.playNextUp()
                        },
                        timeLeft = if (autoPlayEnabled) timeLeft.seconds else null,
                        countdownTotal =
                            preferences.appPreferences.playbackPreferences.autoPlayNextDelaySeconds.seconds,
                        runtime = it.data.runTimeTicks?.ticks,
                        isEpisode = it.type == BaseItemKind.EPISODE,
                        onOneMore = {
                            controllerViewState.hideControls()
                            viewModel.playOneMore()
                        },
                        onStop = { viewModel.navigationManager.goBack() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (subtitleSearchState.status != SubtitleSearchStatus.Inactive) {
        val wasPlaying = remember { player.isPlaying }
        LaunchedEffect(Unit) {
            player.pause()
        }
        val onDismissRequest = {
            if (wasPlaying) {
                player.play()
            }
            viewModel.cancelSubtitleSearch()
        }
        BasicDialog(
            onDismissRequest = onDismissRequest,
            properties =
                DialogProperties(
                    usePlatformDefaultWidth = false,
                ),
        ) {
            Box(modifier = Modifier.padding(Spacing.lg)) {
                DownloadSubtitlesContent(
                    state = subtitleSearchState.status,
                    language = subtitleSearchState.language,
                    onSearch = { lang ->
                        viewModel.searchForSubtitles(lang)
                    },
                    onClickDownload = {
                        viewModel.downloadAndSwitchSubtitles(it.id, wasPlaying)
                    },
                    modifier =
                        Modifier
                            .widthIn(max = 640.dp)
                            .heightIn(max = 400.dp),
                )
            }
        }
    }

    playbackDialog?.let { type ->
        CompositionLocalProvider(LocalPictureSideInset provides pictureSideInset) {
            PlaybackDialog(
                type = type,
                settings =
                    PlaybackSettings(
                        showDebugInfo = showDebugInfo,
                        audioIndex = state.currentPlayback?.audioIndex,
                        audioStreams = state.currentMediaInfo.audioStreams,
                        subtitleIndex = state.currentPlayback?.subtitleIndex,
                        subtitleStreams = state.currentMediaInfo.subtitleStreams,
                        playbackSpeed = playbackSpeed,
                        contentScale = contentScale,
                        videoTransform = videoTransform,
                        videoSizeBase =
                            videoSizeBase(presentationState.videoSizeDp, screenWidthDp, screenHeightDp, contentScale),
                        subtitleDelay = state.currentPlayback?.subtitleDelay ?: Duration.ZERO,
                        hasSubtitleDownloadPermission =
                            remember(userDto) { userDto?.policy?.let { it.isAdministrator || it.enableSubtitleManagement } == true },
                        // TODO Passing through audio prevents changing playback speed
                        // See https://github.com/damontecres/Wholphin/issues/164
                        playbackSpeedEnabled = playerBackend == PlayerBackend.MPV || state.currentPlayback?.audioDecoder != null,
                        subtitleStyleHdr =
                            preferences.appPreferences.interfacePreferences.subtitlesPreferences.useSeparateHdr &&
                                state.currentMediaInfo.videoStream?.hdr == true,
                        maxBitrate = state.maxBitrate,
                    ),
                onDismissRequest = {
                    if (type == PlaybackDialogType.SUBTITLE_STYLE) {
                        // The saved preferences have the style now
                        editingSubtitleStyle = null
                    }
                    playbackDialog =
                        when (type) {
                            // Go back to settings dialog
                            PlaybackDialogType.PLAYBACK_SPEED,
                            PlaybackDialogType.VIDEO_SCALE,
                            PlaybackDialogType.VIDEO_ADJUST,
                            -> PlaybackDialogType.SETTINGS

                            PlaybackDialogType.SUBTITLE_STYLE -> PlaybackDialogType.CAPTIONS

                            else -> null
                        }
                    if (controllerViewState.controlsVisible) {
                        controllerViewState.pulseControls()
                    }
                },
                onControllerInteraction = {
                    controllerViewState.pulseControls(Long.MAX_VALUE)
                },
                onClickPlaybackDialogType = {
                    if (it == PlaybackDialogType.SUBTITLE_DELAY ||
                        it == PlaybackDialogType.VIDEO_ADJUST ||
                        it == PlaybackDialogType.SUBTITLE_STYLE
                    ) {
                        // Hide controls so subtitles are fully visible
                        controllerViewState.hideControls()
                    }
                    playbackDialog = it
                },
                onPlaybackActionClick = onPlaybackActionClick,
                onChangeSubtitleDelay = { viewModel.updateSubtitleDelay(it) },
                onChangeSubtitleStyle = { editingSubtitleStyle = it },
                onVideoAdjustAction = { action ->
                    when (action) {
                        is VideoAdjustAction.Change -> {
                            saveVideoSize(videoSize.copy(transform = action.transform))
                        }

                        VideoAdjustAction.Reset -> {
                            videoTransformStore.reset(currentMediaId, currentSeriesId)
                            videoSize = VideoSizeSetting.PLAIN
                        }
                    }
                },
                enableSubtitleDelay = true,
                enableVideoScale = videoAdjustEnabled,
            )
        }
    }
}

/**
 * Short label for the chosen track, e.g. "ENG · Dolby Digital+ 5.1 1/4": the language code (or
 * the full title when the track has no language), the format, then which of the tracks it is and
 * how many there are to choose from
 */
private fun trackLabel(
    streams: List<SimpleMediaStream>,
    index: Int,
): String? {
    val position = streams.indexOfFirst { it.index == index }
    if (position < 0) return null
    val stream = streams[position]
    val name =
        if (stream.languageCode != null) {
            listOfNotNull(stream.languageCode, stream.formatDetail).joinToString(" · ")
        } else {
            stream.formatDetail ?: stream.displayTitle
        }
    // An en space before the count gives it a little more room than the gaps inside the name
    return if (streams.size > 1) "$name\u2002${position + 1}/${streams.size}" else name
}
