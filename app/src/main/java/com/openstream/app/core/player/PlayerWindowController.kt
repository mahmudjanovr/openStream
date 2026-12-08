package com.openstream.app.core.player

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Provides the hosting [ComponentActivity] to Compose trees even when [androidx.compose.ui.platform.LocalContext]
 * has been overridden with a localized [android.content.Context] via `createConfigurationContext`.
 *
 * Scoped strictly to the Activity's composition and never stored in ViewModels or singletons.
 */
val LocalActivity = staticCompositionLocalOf<ComponentActivity?> { null }

/**
 * Android ARGB `@ColorInt` values for Media3 [androidx.media3.ui.CaptionStyleCompat],
 * converted via Compose [Color.toArgb].
 */
object SubtitleStyleColors {
    val foregroundArgb: Int = Color.White.toArgb()
    val backgroundArgb: Int = Color(0xB3000000).toArgb()
    val windowArgb: Int = Color.Transparent.toArgb()
    val edgeArgb: Int = Color.Black.toArgb()
}

enum class PlayerBackAction {
    EXIT_FULLSCREEN,
    EXIT_PLAYER
}

enum class PlayerKeyAction {
    TOGGLE_PLAY_PAUSE,
    PLAY,
    PAUSE,
    SEEK_BACK,
    SEEK_FORWARD,
    SHOW_CONTROLS,
    OPEN_SUBTITLES
}

/**
 * Pure policy helpers governing Picture-in-Picture, fullscreen system bars, and orientation
 * transitions for the Media3 player screen.
 */
object PlayerLifecyclePolicy {

    fun canEnterPictureInPicture(
        sdkInt: Int = Build.VERSION.SDK_INT,
        hasPipFeature: Boolean
    ): Boolean = sdkInt >= Build.VERSION_CODES.O && hasPipFeature

    fun shouldPauseOnLifecyclePause(isInPictureInPicture: Boolean): Boolean = !isInPictureInPicture

    fun shouldPauseOnLifecycleStop(): Boolean = true

    fun shouldShowControls(
        areControlsVisible: Boolean,
        isInPictureInPicture: Boolean,
        hasError: Boolean = false,
        isLoading: Boolean = false
    ): Boolean = areControlsVisible && !isInPictureInPicture && !hasError && !isLoading

    fun shouldHideSystemBars(
        isFullscreen: Boolean,
        isInPictureInPicture: Boolean
    ): Boolean = isFullscreen && !isInPictureInPicture

    fun targetOrientationForFullscreenToggle(currentlyFullscreen: Boolean): Int {
        return if (currentlyFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    fun resolveBackAction(
        isFullscreen: Boolean,
        isInPictureInPicture: Boolean
    ): PlayerBackAction {
        return if (isFullscreen && !isInPictureInPicture) {
            PlayerBackAction.EXIT_FULLSCREEN
        } else {
            PlayerBackAction.EXIT_PLAYER
        }
    }

    fun orientationOnPlayerExit(): Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
}

/**
 * Pure policy helpers for controls auto-hide timeout and DPAD / keyboard / TV remote mapping.
 */
object PlayerInteractionPolicy {
    const val CONTROLS_AUTO_HIDE_MS: Long = 3_500L

    fun shouldAutoHideControls(
        controlsVisible: Boolean,
        isPlaying: Boolean,
        isScrubbing: Boolean,
        isDialogOpen: Boolean,
        isInPictureInPicture: Boolean,
        hasError: Boolean = false,
        isLoading: Boolean = false
    ): Boolean {
        return controlsVisible &&
            isPlaying &&
            !isScrubbing &&
            !isDialogOpen &&
            !isInPictureInPicture &&
            !hasError &&
            !isLoading
    }

    /**
     * Maps hardware/remote key codes to player actions.
     *
     * When [controlsVisible] is true, directional DPAD keys (LEFT/RIGHT/UP/DOWN) and DPAD_CENTER/ENTER
     * return null so Compose's focus traversal and focused-control activation handle them naturally,
     * while dedicated media keys and Space always execute directly.
     */
    fun mapKeyEvent(keyCode: Int, controlsVisible: Boolean): PlayerKeyAction? {
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_SPACE -> PlayerKeyAction.TOGGLE_PLAY_PAUSE
            KeyEvent.KEYCODE_MEDIA_PLAY -> PlayerKeyAction.PLAY
            KeyEvent.KEYCODE_MEDIA_PAUSE -> PlayerKeyAction.PAUSE
            KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerKeyAction.SEEK_BACK
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerKeyAction.SEEK_FORWARD
            KeyEvent.KEYCODE_CAPTIONS -> PlayerKeyAction.OPEN_SUBTITLES
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> if (!controlsVisible) PlayerKeyAction.TOGGLE_PLAY_PAUSE else null
            KeyEvent.KEYCODE_DPAD_LEFT -> if (!controlsVisible) PlayerKeyAction.SEEK_BACK else null
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (!controlsVisible) PlayerKeyAction.SEEK_FORWARD else null
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN -> if (!controlsVisible) PlayerKeyAction.SHOW_CONTROLS else null
            else -> null
        }
    }
}

/**
 * Pure helpers for updating subtitle and audio track selection state without interrupting playback.
 */
object PlayerTrackPolicy {
    fun applySubtitleSelection(
        tracks: List<SubtitleTrack>,
        languageCode: String?
    ): Pair<List<SubtitleTrack>, SubtitleTrack?> {
        if (languageCode == null) {
            return tracks.map { it.copy(isSelected = false) } to null
        }
        val updated = tracks.map { it.copy(isSelected = it.language == languageCode) }
        val selected = updated.firstOrNull { it.isSelected }
        return updated to selected
    }

    fun applyAudioSelection(
        tracks: List<AudioTrack>,
        languageCode: String
    ): Pair<List<AudioTrack>, AudioTrack?> {
        val updated = tracks.map { it.copy(isSelected = it.language == languageCode) }
        val selected = updated.firstOrNull { it.isSelected }
        return updated to selected
    }
}
