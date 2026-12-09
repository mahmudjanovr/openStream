package com.openstream.app.feature.player

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.util.Rational
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.openstream.app.R
import com.openstream.app.core.common.UiState
import com.openstream.app.core.designsystem.component.OpenStreamBadge
import com.openstream.app.core.designsystem.component.OpenStreamBadgeVariant
import com.openstream.app.core.designsystem.component.OpenStreamButton
import com.openstream.app.core.designsystem.component.OpenStreamButtonVariant
import com.openstream.app.core.designsystem.component.OpenStreamLoadingIndicator
import com.openstream.app.core.designsystem.theme.OpenStreamTheme
import com.openstream.app.core.player.AudioTrack
import com.openstream.app.core.player.LocalActivity
import com.openstream.app.core.player.PlaybackProgress
import com.openstream.app.core.player.PlayerBackAction
import com.openstream.app.core.player.PlayerInteractionPolicy
import com.openstream.app.core.player.PlayerKeyAction
import com.openstream.app.core.player.PlayerLifecyclePolicy
import com.openstream.app.core.player.QualityOption
import com.openstream.app.core.player.SubtitleStyleColors
import com.openstream.app.core.player.SubtitleTrack
import com.openstream.app.domain.model.Movie
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private val ControlsOverlayGradient = Brush.verticalGradient(
    listOf(
        Color.Black.copy(alpha = 0.8f),
        Color.Transparent,
        Color.Black.copy(alpha = 0.85f)
    )
)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activity = LocalActivity.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val isPipSupported = remember(activity) {
        activity != null && PlayerLifecyclePolicy.canEnterPictureInPicture(
            sdkInt = Build.VERSION.SDK_INT,
            hasPipFeature = activity.packageManager.hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE
            )
        )
    }

    val uiState by viewModel.uiState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()

    var areControlsVisible by remember { mutableStateOf(true) }
    var isFullscreen by remember { mutableStateOf(isLandscape) }
    var isScrubbing by remember { mutableStateOf(false) }
    var lastInteractionCounter by remember { mutableIntStateOf(0) }

    // Keep fullscreen state synchronized with live device orientation changes
    LaunchedEffect(isLandscape) {
        isFullscreen = isLandscape
    }

    // Dialog states for Subtitles, Audio, and Quality
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }

    val anyDialogOpen = showSubtitleDialog || showAudioDialog || showQualityDialog
    val isLoading = uiState is UiState.Loading
    val hasError = uiState is UiState.Error || uiState is UiState.Empty || playerState.errorMessage != null
    val controlsVisible = PlayerLifecyclePolicy.shouldShowControls(
        areControlsVisible = areControlsVisible,
        isInPictureInPicture = playerState.isPictureInPicture,
        hasError = hasError,
        isLoading = isLoading
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }

    fun markUserInteraction(showControls: Boolean = true) {
        if (showControls) {
            areControlsVisible = true
        }
        lastInteractionCounter++
    }

    // Auto-hide controls timer (resets on every interaction and pauses during scrubbing/dialogs)
    LaunchedEffect(
        controlsVisible,
        playerState.isPlaying,
        isScrubbing,
        anyDialogOpen,
        playerState.isPictureInPicture,
        hasError,
        isLoading,
        lastInteractionCounter
    ) {
        if (PlayerInteractionPolicy.shouldAutoHideControls(
                controlsVisible = controlsVisible,
                isPlaying = playerState.isPlaying,
                isScrubbing = isScrubbing,
                isDialogOpen = anyDialogOpen,
                isInPictureInPicture = playerState.isPictureInPicture,
                hasError = hasError,
                isLoading = isLoading
            )
        ) {
            delay(PlayerInteractionPolicy.CONTROLS_AUTO_HIDE_MS)
            areControlsVisible = false
        }
    }

    // Keep DPAD/keyboard focus anchored cleanly as controls show or hide
    LaunchedEffect(controlsVisible, anyDialogOpen, hasError, isLoading) {
        if (anyDialogOpen || hasError || isLoading) return@LaunchedEffect
        if (controlsVisible) {
            runCatching { playPauseFocusRequester.requestFocus() }
        } else {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    // Observe Picture-in-Picture mode changes on the hosting Activity
    DisposableEffect(activity) {
        if (activity == null) {
            return@DisposableEffect onDispose {}
        }

        val initialInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            activity.isInPictureInPictureMode
        viewModel.setPictureInPictureMode(initialInPip)

        val pipListener = Consumer<PictureInPictureModeChangedInfo> { info ->
            val inPip = info.isInPictureInPictureMode
            viewModel.setPictureInPictureMode(inPip)
            if (!inPip) {
                markUserInteraction(showControls = true)
            }
        }
        activity.addOnPictureInPictureModeChangedListener(pipListener)

        onDispose {
            activity.removeOnPictureInPictureModeChangedListener(pipListener)
            viewModel.setPictureInPictureMode(false)
        }
    }

    // Manage immersive system bars for fullscreen mode and PiP transitions
    DisposableEffect(activity, isFullscreen, playerState.isPictureInPicture) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            val hideBars = PlayerLifecyclePolicy.shouldHideSystemBars(
                isFullscreen = isFullscreen,
                isInPictureInPicture = playerState.isPictureInPicture
            )
            if (hideBars) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {}
    }

    // Lifecycle observer for PiP-aware pause/stop and clean window/orientation restoration on exit
    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    val inPip = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        activity?.isInPictureInPictureMode == true) ||
                        viewModel.playerState.value.isPictureInPicture
                    if (PlayerLifecyclePolicy.shouldPauseOnLifecyclePause(inPip)) {
                        viewModel.onPausePlayback()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    if (PlayerLifecyclePolicy.shouldPauseOnLifecycleStop()) {
                        viewModel.onPausePlayback()
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.saveCurrentProgress()
            activity?.window?.let { window ->
                WindowInsetsControllerCompat(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            activity?.requestedOrientation = PlayerLifecyclePolicy.orientationOnPlayerExit()
        }
    }

    fun exitPlayer() {
        viewModel.saveCurrentProgress()
        activity?.requestedOrientation = PlayerLifecyclePolicy.orientationOnPlayerExit()
        onNavigateBack()
    }

    fun handleBack() {
        when (PlayerLifecyclePolicy.resolveBackAction(isFullscreen, playerState.isPictureInPicture)) {
            PlayerBackAction.EXIT_FULLSCREEN -> {
                isFullscreen = false
                activity?.requestedOrientation =
                    PlayerLifecyclePolicy.targetOrientationForFullscreenToggle(currentlyFullscreen = true)
                markUserInteraction(showControls = true)
            }
            PlayerBackAction.EXIT_PLAYER -> exitPlayer()
        }
    }

    BackHandler {
        handleBack()
    }

    // Track Selection Dialogs
    if (showSubtitleDialog) {
        SubtitleSelectionDialog(
            available = playerState.availableSubtitles,
            selected = playerState.selectedSubtitle,
            onSelect = { lang ->
                viewModel.selectSubtitle(lang)
                showSubtitleDialog = false
                markUserInteraction(showControls = true)
            },
            onDismiss = {
                showSubtitleDialog = false
                markUserInteraction(showControls = true)
            }
        )
    }

    if (showAudioDialog) {
        AudioTrackSelectionDialog(
            available = playerState.availableAudioTracks,
            selected = playerState.selectedAudioTrack,
            onSelect = { lang ->
                viewModel.selectAudioTrack(lang)
                showAudioDialog = false
                markUserInteraction(showControls = true)
            },
            onDismiss = {
                showAudioDialog = false
                markUserInteraction(showControls = true)
            }
        )
    }

    if (showQualityDialog) {
        QualitySelectionDialog(
            available = playerState.availableQualities,
            selected = playerState.selectedQuality,
            onSelect = { opt ->
                viewModel.switchQuality(opt)
                showQualityDialog = false
                markUserInteraction(showControls = true)
            },
            onDismiss = {
                showQualityDialog = false
                markUserInteraction(showControls = true)
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown || isLoading || hasError) {
                    return@onPreviewKeyEvent false
                }
                val action = PlayerInteractionPolicy.mapKeyEvent(
                    keyCode = keyEvent.nativeKeyEvent.keyCode,
                    controlsVisible = controlsVisible
                )
                if (action == null) {
                    // Keep auto-hide timer fresh while navigating controls with DPAD
                    if (controlsVisible) {
                        markUserInteraction(showControls = false)
                    }
                    return@onPreviewKeyEvent false
                }
                when (action) {
                    PlayerKeyAction.TOGGLE_PLAY_PAUSE -> {
                        viewModel.playerManager.togglePlayPause()
                        markUserInteraction(showControls = true)
                        true
                    }
                    PlayerKeyAction.PLAY -> {
                        viewModel.playerManager.play()
                        markUserInteraction(showControls = true)
                        true
                    }
                    PlayerKeyAction.PAUSE -> {
                        viewModel.playerManager.pause()
                        markUserInteraction(showControls = true)
                        true
                    }
                    PlayerKeyAction.SEEK_BACK -> {
                        viewModel.playerManager.seekBack(10_000)
                        markUserInteraction(showControls = true)
                        true
                    }
                    PlayerKeyAction.SEEK_FORWARD -> {
                        viewModel.playerManager.seekForward(10_000)
                        markUserInteraction(showControls = true)
                        true
                    }
                    PlayerKeyAction.SHOW_CONTROLS -> {
                        markUserInteraction(showControls = true)
                        true
                    }
                    PlayerKeyAction.OPEN_SUBTITLES -> {
                        showSubtitleDialog = true
                        markUserInteraction(showControls = true)
                        true
                    }
                }
            }
            .pointerInput(isLoading, hasError, playerState.isPictureInPicture) {
                if (isLoading || hasError || playerState.isPictureInPicture) return@pointerInput
                detectTapGestures(
                    onTap = {
                        areControlsVisible = !areControlsVisible
                        if (areControlsVisible) {
                            lastInteractionCounter++
                        }
                    },
                    onDoubleTap = { offset ->
                        if (offset.x < size.width / 2f) {
                            viewModel.playerManager.seekBack(10_000)
                        } else {
                            viewModel.playerManager.seekForward(10_000)
                        }
                        markUserInteraction(showControls = true)
                    }
                )
            }
    ) {
        // Video View
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = viewModel.playerManager.getOrCreatePlayer()
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    keepScreenOn = true

                    // High contrast cinematic subtitle styling using Android ARGB color ints
                    val captionStyle = CaptionStyleCompat(
                        SubtitleStyleColors.foregroundArgb,
                        SubtitleStyleColors.backgroundArgb,
                        SubtitleStyleColors.windowArgb,
                        CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        SubtitleStyleColors.edgeArgb,
                        null
                    )
                    subtitleView?.setStyle(captionStyle)
                }
            },
            update = { playerView ->
                val activePlayer = viewModel.playerManager.getCurrentPlayer()
                if (playerView.player !== activePlayer) {
                    playerView.player = activePlayer
                }
            },
            onRelease = { playerView ->
                playerView.player = null
            },
            modifier = Modifier.fillMaxSize()
        )

        // Initial movie loading overlay
        if (uiState is UiState.Loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                OpenStreamLoadingIndicator(message = stringResource(R.string.common_loading))
            }
        }

        // Buffering Indicator
        if (uiState is UiState.Success && playerState.isBuffering) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = OpenStreamTheme.colors.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.medium))
                    Text(
                        text = stringResource(R.string.player_buffering),
                        style = OpenStreamTheme.typography.bodyMedium,
                        color = OpenStreamTheme.colors.textPrimary
                    )
                }
            }
        }

        // Load Error or Playback Error Overlay
        val loadErrorState = uiState as? UiState.Error
        val playbackErrorMessage = playerState.errorMessage
        if (loadErrorState != null || uiState is UiState.Empty || playbackErrorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(OpenStreamTheme.spacing.large),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                ) {
                    Text(
                        text = stringResource(R.string.player_error_title),
                        style = OpenStreamTheme.typography.displayMedium,
                        color = OpenStreamTheme.colors.textPrimary
                    )
                    Text(
                        text = loadErrorState?.message?.takeIf { it.isNotBlank() }
                            ?: playbackErrorMessage?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.player_error_desc),
                        style = OpenStreamTheme.typography.bodyMedium,
                        color = OpenStreamTheme.colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                    Row(horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)) {
                        OpenStreamButton(
                            text = stringResource(R.string.common_close),
                            onClick = { exitPlayer() },
                            variant = OpenStreamButtonVariant.Outlined
                        )
                        OpenStreamButton(
                            text = stringResource(R.string.player_retry),
                            onClick = {
                                if (loadErrorState != null || uiState is UiState.Empty) {
                                    viewModel.loadMovieAndStartPlayback()
                                } else {
                                    viewModel.retryPlayback()
                                }
                            },
                            variant = OpenStreamButtonVariant.Primary
                        )
                    }
                }
            }
        }

        // Cinematic Controls Overlay (Hidden when in PiP, loading, or error state)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val movie = (uiState as? UiState.Success<Movie>)?.data
            val playPauseDescription = stringResource(
                if (playerState.isPlaying) R.string.content_desc_pause else R.string.content_desc_play
            )
            val speedDescription = stringResource(R.string.player_speed)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ControlsOverlayGradient)
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { exitPlayer() },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.8f))
                            .playerFocusRing(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.content_desc_back),
                            tint = OpenStreamTheme.colors.textPrimary
                        )
                    }

                    Spacer(modifier = Modifier.width(OpenStreamTheme.spacing.medium))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = movie?.title ?: "",
                            style = OpenStreamTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = OpenStreamTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.player_stream_info),
                            style = OpenStreamTheme.typography.labelSmall,
                            color = OpenStreamTheme.colors.accent
                        )
                    }

                    OpenStreamBadge(
                        text = stringResource(R.string.detail_badge_public_domain),
                        variant = OpenStreamBadgeVariant.Gold
                    )
                }

                // Center Action Controls
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(40.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Rewind 10s
                    IconButton(
                        onClick = {
                            viewModel.playerManager.seekBack(10_000)
                            markUserInteraction(showControls = true)
                        },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.75f))
                            .playerFocusRing(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastRewind,
                            contentDescription = stringResource(R.string.player_rewind_10),
                            tint = OpenStreamTheme.colors.textPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    // Play / Pause Toggle (default DPAD focus target)
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(OpenStreamTheme.colors.accent)
                            .border(2.dp, OpenStreamTheme.colors.accent, CircleShape)
                            .focusRequester(playPauseFocusRequester)
                            .playerFocusRing(CircleShape, focusedColor = Color.White)
                            .semantics {
                                contentDescription = playPauseDescription
                            }
                            .clickable(role = Role.Button) {
                                viewModel.playerManager.togglePlayPause()
                                markUserInteraction(showControls = true)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = OpenStreamTheme.colors.background,
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    // Forward 10s
                    IconButton(
                        onClick = {
                            viewModel.playerManager.seekForward(10_000)
                            markUserInteraction(showControls = true)
                        },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.75f))
                            .playerFocusRing(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = stringResource(R.string.player_forward_10),
                            tint = OpenStreamTheme.colors.textPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Bottom Progress Bar, Advanced Settings & Time
                var scrubProgress by remember { mutableFloatStateOf(0f) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    PlayerSeekSlider(
                        playbackProgressFlow = viewModel.playbackProgress,
                        isScrubbing = isScrubbing,
                        scrubProgress = scrubProgress,
                        onScrubChange = { newFraction ->
                            if (!isScrubbing) isScrubbing = true
                            scrubProgress = newFraction
                            markUserInteraction(showControls = true)
                        },
                        onScrubFinished = { targetMs ->
                            if (targetMs >= 0L) {
                                viewModel.playerManager.seekTo(targetMs)
                            }
                            isScrubbing = false
                            markUserInteraction(showControls = true)
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerElapsedTimeText(
                            playbackProgressFlow = viewModel.playbackProgress,
                            isScrubbing = isScrubbing,
                            scrubProgress = scrubProgress
                        )

                        // Secondary control actions: Speed, Subtitle, Audio, Quality, PiP
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Speed Selector
                            TextButton(
                                onClick = {
                                    val nextSpeed = when (playerState.playbackSpeed) {
                                        1.0f -> 1.25f
                                        1.25f -> 1.5f
                                        1.5f -> 0.75f
                                        else -> 1.0f
                                    }
                                    viewModel.setPlaybackSpeed(nextSpeed)
                                    markUserInteraction(showControls = true)
                                },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .playerFocusRing(RoundedCornerShape(8.dp))
                                    .semantics {
                                        contentDescription = "$speedDescription: ${playerState.playbackSpeed}x"
                                    }
                            ) {
                                Text(
                                    text = "${playerState.playbackSpeed}x",
                                    style = OpenStreamTheme.typography.labelSmall,
                                    color = OpenStreamTheme.colors.accent
                                )
                            }

                            // Subtitle selector (always accessible; shows empty state when stream has no tracks)
                            IconButton(
                                onClick = {
                                    showSubtitleDialog = true
                                    markUserInteraction(showControls = true)
                                },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .size(44.dp)
                                    .playerFocusRing(CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ClosedCaption,
                                    contentDescription = stringResource(R.string.player_subtitles),
                                    tint = if (playerState.selectedSubtitle != null) {
                                        OpenStreamTheme.colors.accent
                                    } else {
                                        OpenStreamTheme.colors.textPrimary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Audio track selector (always accessible; shows empty state when no tracks available)
                            IconButton(
                                onClick = {
                                    showAudioDialog = true
                                    markUserInteraction(showControls = true)
                                },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .size(44.dp)
                                    .playerFocusRing(CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Audiotrack,
                                    contentDescription = stringResource(R.string.player_audio_tracks),
                                    tint = if (playerState.selectedAudioTrack != null && playerState.availableAudioTracks.size > 1) {
                                        OpenStreamTheme.colors.accent
                                    } else {
                                        OpenStreamTheme.colors.textPrimary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Quality selector (if multiple stream variants exist)
                            if (playerState.availableQualities.size > 1) {
                                IconButton(
                                    onClick = {
                                        showQualityDialog = true
                                        markUserInteraction(showControls = true)
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .size(44.dp)
                                        .playerFocusRing(CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.HighQuality,
                                        contentDescription = stringResource(R.string.player_quality),
                                        tint = OpenStreamTheme.colors.textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Picture-in-Picture Button
                            if (isPipSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                IconButton(
                                    onClick = {
                                        val pipParams = PictureInPictureParams.Builder()
                                            .setAspectRatio(Rational(16, 9))
                                            .build()
                                        activity?.enterPictureInPictureMode(pipParams)
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                        .size(44.dp)
                                        .playerFocusRing(CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PictureInPicture,
                                        contentDescription = stringResource(R.string.player_pip_mode),
                                        tint = OpenStreamTheme.colors.textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlayerDurationTimeText(playbackProgressFlow = viewModel.playbackProgress)

                            Spacer(modifier = Modifier.width(OpenStreamTheme.spacing.small))

                            IconButton(
                                onClick = {
                                    val wasFullscreen = isFullscreen
                                    isFullscreen = !wasFullscreen
                                    activity?.requestedOrientation =
                                        PlayerLifecyclePolicy.targetOrientationForFullscreenToggle(
                                            currentlyFullscreen = wasFullscreen
                                        )
                                    markUserInteraction(showControls = true)
                                },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .size(44.dp)
                                    .playerFocusRing(CircleShape)
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = stringResource(R.string.player_fullscreen),
                                    tint = OpenStreamTheme.colors.textPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerSeekSlider(
    playbackProgressFlow: StateFlow<PlaybackProgress>,
    isScrubbing: Boolean,
    scrubProgress: Float,
    onScrubChange: (Float) -> Unit,
    onScrubFinished: (Long) -> Unit
) {
    val progress by playbackProgressFlow.collectAsState()
    val duration = progress.durationMs
    val progressFraction = if (duration > 0L) {
        (progress.currentPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Slider(
        value = if (isScrubbing) scrubProgress else progressFraction,
        onValueChange = onScrubChange,
        onValueChangeFinished = {
            val targetMs = if (duration > 0L) (scrubProgress * duration).toLong() else -1L
            onScrubFinished(targetMs)
        },
        enabled = duration > 0L,
        colors = SliderDefaults.colors(
            thumbColor = OpenStreamTheme.colors.accent,
            activeTrackColor = OpenStreamTheme.colors.accent,
            inactiveTrackColor = OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun PlayerElapsedTimeText(
    playbackProgressFlow: StateFlow<PlaybackProgress>,
    isScrubbing: Boolean,
    scrubProgress: Float
) {
    val progress by playbackProgressFlow.collectAsState()
    val currentPos = if (isScrubbing) {
        (scrubProgress * progress.durationMs).toLong()
    } else {
        progress.currentPositionMs
    }
    Text(
        text = formatTime(currentPos),
        style = OpenStreamTheme.typography.labelMedium,
        color = OpenStreamTheme.colors.textPrimary
    )
}

@Composable
private fun PlayerDurationTimeText(
    playbackProgressFlow: StateFlow<PlaybackProgress>
) {
    val progress by playbackProgressFlow.collectAsState()
    Text(
        text = formatTime(progress.durationMs),
        style = OpenStreamTheme.typography.labelMedium,
        color = OpenStreamTheme.colors.textSecondary
    )
}

@Composable
private fun SubtitleSelectionDialog(
    available: List<SubtitleTrack>,
    selected: SubtitleTrack?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.player_subtitles),
                style = OpenStreamTheme.typography.displayMedium,
                color = OpenStreamTheme.colors.textPrimary
            )
        },
        text = {
            if (available.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_subtitles_empty),
                    style = OpenStreamTheme.typography.bodyMedium,
                    color = OpenStreamTheme.colors.textSecondary
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        TrackOptionRow(
                            title = stringResource(R.string.player_subtitles_off),
                            isSelected = selected == null,
                            onClick = { onSelect(null) }
                        )
                    }
                    items(available, key = { it.id }) { track ->
                        TrackOptionRow(
                            title = track.name,
                            isSelected = selected?.id == track.id,
                            onClick = { onSelect(track.language) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.common_close), color = OpenStreamTheme.colors.accent)
            }
        },
        containerColor = OpenStreamTheme.colors.surface,
        shape = RoundedCornerShape(16.dp)
    )
}

@Composable
private fun AudioTrackSelectionDialog(
    available: List<AudioTrack>,
    selected: AudioTrack?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.player_audio_tracks),
                style = OpenStreamTheme.typography.displayMedium,
                color = OpenStreamTheme.colors.textPrimary
            )
        },
        text = {
            if (available.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_audio_empty),
                    style = OpenStreamTheme.typography.bodyMedium,
                    color = OpenStreamTheme.colors.textSecondary
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(available, key = { it.id }) { track ->
                        TrackOptionRow(
                            title = track.name,
                            isSelected = selected?.id == track.id,
                            onClick = { onSelect(track.language) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.common_close), color = OpenStreamTheme.colors.accent)
            }
        },
        containerColor = OpenStreamTheme.colors.surface,
        shape = RoundedCornerShape(16.dp)
    )
}

@Composable
private fun QualitySelectionDialog(
    available: List<QualityOption>,
    selected: QualityOption?,
    onSelect: (QualityOption) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.player_quality),
                style = OpenStreamTheme.typography.displayMedium,
                color = OpenStreamTheme.colors.textPrimary
            )
        },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(available, key = { it.url }) { option ->
                    TrackOptionRow(
                        title = option.label,
                        isSelected = selected?.url == option.url,
                        onClick = { onSelect(option) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.common_close), color = OpenStreamTheme.colors.accent)
            }
        },
        containerColor = OpenStreamTheme.colors.surface,
        shape = RoundedCornerShape(16.dp)
    )
}

@Composable
private fun TrackOptionRow(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val rowShape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(rowShape)
            .background(if (isSelected) OpenStreamTheme.colors.surfaceElevated else Color.Transparent)
            .playerFocusRing(rowShape)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = OpenStreamTheme.typography.bodyMedium,
            color = if (isSelected) OpenStreamTheme.colors.accent else OpenStreamTheme.colors.textPrimary
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = OpenStreamTheme.colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun Modifier.playerFocusRing(
    shape: Shape,
    focusedColor: Color? = null
): Modifier {
    var isFocused by remember { mutableStateOf(false) }
    val ringColor = focusedColor ?: OpenStreamTheme.colors.accent
    return this
        .onFocusChanged { isFocused = it.isFocused }
        .then(
            if (isFocused) {
                Modifier.border(width = 2.dp, color = ringColor, shape = shape)
            } else {
                Modifier
            }
        )
}

private fun formatTime(millis: Long): String {
    if (millis <= 0) return "00:00"
    val totalSeconds = millis / 1000
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}
