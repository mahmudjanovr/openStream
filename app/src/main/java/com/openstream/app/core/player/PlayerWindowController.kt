package com.openstream.app.core.player

import android.content.pm.ActivityInfo
import android.os.Build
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
        isInPictureInPicture: Boolean
    ): Boolean = areControlsVisible && !isInPictureInPicture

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

    fun orientationOnPlayerExit(): Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
}
