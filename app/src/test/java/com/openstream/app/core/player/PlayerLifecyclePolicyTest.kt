package com.openstream.app.core.player

import android.content.pm.ActivityInfo
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLifecyclePolicyTest {

    @Test
    fun canEnterPictureInPicture_requiresApi26AndSystemFeature() {
        assertTrue(
            PlayerLifecyclePolicy.canEnterPictureInPicture(
                sdkInt = Build.VERSION_CODES.O,
                hasPipFeature = true
            )
        )
        assertFalse(
            PlayerLifecyclePolicy.canEnterPictureInPicture(
                sdkInt = Build.VERSION_CODES.O,
                hasPipFeature = false
            )
        )
        assertFalse(
            PlayerLifecyclePolicy.canEnterPictureInPicture(
                sdkInt = Build.VERSION_CODES.N_MR1,
                hasPipFeature = true
            )
        )
    }

    @Test
    fun lifecyclePause_doesNotPauseWhenInPictureInPicture() {
        assertFalse(PlayerLifecyclePolicy.shouldPauseOnLifecyclePause(isInPictureInPicture = true))
        assertTrue(PlayerLifecyclePolicy.shouldPauseOnLifecyclePause(isInPictureInPicture = false))
    }

    @Test
    fun lifecycleStop_alwaysPausesPlayback() {
        assertTrue(PlayerLifecyclePolicy.shouldPauseOnLifecycleStop())
    }

    @Test
    fun controlsVisibility_hidesDuringPictureInPictureAndRestoresOnExit() {
        assertFalse(
            PlayerLifecyclePolicy.shouldShowControls(
                areControlsVisible = true,
                isInPictureInPicture = true
            )
        )
        assertTrue(
            PlayerLifecyclePolicy.shouldShowControls(
                areControlsVisible = true,
                isInPictureInPicture = false
            )
        )
        assertFalse(
            PlayerLifecyclePolicy.shouldShowControls(
                areControlsVisible = false,
                isInPictureInPicture = false
            )
        )
    }

    @Test
    fun systemBarsVisibility_hidesOnlyWhenFullscreenAndNotInPip() {
        assertTrue(
            PlayerLifecyclePolicy.shouldHideSystemBars(
                isFullscreen = true,
                isInPictureInPicture = false
            )
        )
        assertFalse(
            PlayerLifecyclePolicy.shouldHideSystemBars(
                isFullscreen = true,
                isInPictureInPicture = true
            )
        )
        assertFalse(
            PlayerLifecyclePolicy.shouldHideSystemBars(
                isFullscreen = false,
                isInPictureInPicture = false
            )
        )
    }

    @Test
    fun fullscreenToggle_requestsLandscapeOnEnterAndRestoresUnspecifiedOnExit() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            PlayerLifecyclePolicy.targetOrientationForFullscreenToggle(currentlyFullscreen = false)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            PlayerLifecyclePolicy.targetOrientationForFullscreenToggle(currentlyFullscreen = true)
        )
    }

    @Test
    fun playerExit_restoresUnspecifiedOrientation() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            PlayerLifecyclePolicy.orientationOnPlayerExit()
        )
    }

    @Test
    fun subtitleStyleColors_matchExpectedArgbInts() {
        assertEquals(0xFFFFFFFF.toInt(), SubtitleStyleColors.foregroundArgb)
        assertEquals(0xB3000000.toInt(), SubtitleStyleColors.backgroundArgb)
        assertEquals(0x00000000, SubtitleStyleColors.windowArgb)
        assertEquals(0xFF000000.toInt(), SubtitleStyleColors.edgeArgb)
    }
}
