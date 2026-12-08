package com.openstream.app.core.player

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun controlsVisibility_hidesDuringPictureInPictureLoadingAndError() {
        assertFalse(
            PlayerLifecyclePolicy.shouldShowControls(
                areControlsVisible = true,
                isInPictureInPicture = true
            )
        )
        assertFalse(
            PlayerLifecyclePolicy.shouldShowControls(
                areControlsVisible = true,
                isInPictureInPicture = false,
                hasError = true
            )
        )
        assertFalse(
            PlayerLifecyclePolicy.shouldShowControls(
                areControlsVisible = true,
                isInPictureInPicture = false,
                isLoading = true
            )
        )
        assertTrue(
            PlayerLifecyclePolicy.shouldShowControls(
                areControlsVisible = true,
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
    fun backAction_exitsFullscreenFirstThenExitsPlayer() {
        assertEquals(
            PlayerBackAction.EXIT_FULLSCREEN,
            PlayerLifecyclePolicy.resolveBackAction(isFullscreen = true, isInPictureInPicture = false)
        )
        assertEquals(
            PlayerBackAction.EXIT_PLAYER,
            PlayerLifecyclePolicy.resolveBackAction(isFullscreen = false, isInPictureInPicture = false)
        )
        assertEquals(
            PlayerBackAction.EXIT_PLAYER,
            PlayerLifecyclePolicy.resolveBackAction(isFullscreen = true, isInPictureInPicture = true)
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

    @Test
    fun autoHidePolicy_pausesWhenNotPlayingOrScrubbingOrDialogOpen() {
        assertTrue(
            PlayerInteractionPolicy.shouldAutoHideControls(
                controlsVisible = true,
                isPlaying = true,
                isScrubbing = false,
                isDialogOpen = false,
                isInPictureInPicture = false
            )
        )
        assertFalse(
            PlayerInteractionPolicy.shouldAutoHideControls(
                controlsVisible = true,
                isPlaying = false,
                isScrubbing = false,
                isDialogOpen = false,
                isInPictureInPicture = false
            )
        )
        assertFalse(
            PlayerInteractionPolicy.shouldAutoHideControls(
                controlsVisible = true,
                isPlaying = true,
                isScrubbing = true,
                isDialogOpen = false,
                isInPictureInPicture = false
            )
        )
        assertFalse(
            PlayerInteractionPolicy.shouldAutoHideControls(
                controlsVisible = true,
                isPlaying = true,
                isScrubbing = false,
                isDialogOpen = true,
                isInPictureInPicture = false
            )
        )
    }

    @Test
    fun keyEventMapping_handlesMediaKeysAlwaysAndAllowsDpadFocusWhenControlsVisible() {
        // Dedicated media keys always map regardless of controls visibility
        assertEquals(
            PlayerKeyAction.TOGGLE_PLAY_PAUSE,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, controlsVisible = true)
        )
        assertEquals(
            PlayerKeyAction.TOGGLE_PLAY_PAUSE,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_SPACE, controlsVisible = true)
        )
        assertEquals(
            PlayerKeyAction.SEEK_BACK,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_REWIND, controlsVisible = true)
        )
        assertEquals(
            PlayerKeyAction.SEEK_FORWARD,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, controlsVisible = true)
        )
        assertEquals(
            PlayerKeyAction.OPEN_SUBTITLES,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_CAPTIONS, controlsVisible = true)
        )

        // When controls are hidden, DPAD keys act as direct playback/reveal shortcuts
        assertEquals(
            PlayerKeyAction.TOGGLE_PLAY_PAUSE,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, controlsVisible = false)
        )
        assertEquals(
            PlayerKeyAction.SEEK_BACK,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, controlsVisible = false)
        )
        assertEquals(
            PlayerKeyAction.SEEK_FORWARD,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, controlsVisible = false)
        )
        assertEquals(
            PlayerKeyAction.SHOW_CONTROLS,
            PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_DPAD_UP, controlsVisible = false)
        )

        // When controls are visible, directional DPAD & enter defer to Compose focus traversal
        assertNull(PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, controlsVisible = true))
        assertNull(PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, controlsVisible = true))
        assertNull(PlayerInteractionPolicy.mapKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, controlsVisible = true))
    }

    @Test
    fun trackPolicy_updatesSubtitleAndAudioSelectionsCleanly() {
        val subtitles = listOf(
            SubtitleTrack(id = "en-0", name = "English", language = "en", isSelected = false),
            SubtitleTrack(id = "ru-1", name = "Russian", language = "ru", isSelected = false)
        )
        val (selectedList, selectedSub) = PlayerTrackPolicy.applySubtitleSelection(subtitles, "ru")
        assertEquals("ru-1", selectedSub?.id)
        assertFalse(selectedList[0].isSelected)
        assertTrue(selectedList[1].isSelected)

        val (disabledList, disabledSub) = PlayerTrackPolicy.applySubtitleSelection(selectedList, null)
        assertNull(disabledSub)
        assertTrue(disabledList.none { it.isSelected })

        val audios = listOf(
            AudioTrack(id = "en-0", name = "EN (Stereo)", language = "en", isSelected = true),
            AudioTrack(id = "uz-1", name = "UZ (Stereo)", language = "uz", isSelected = false)
        )
        val (updatedAudio, selectedAudio) = PlayerTrackPolicy.applyAudioSelection(audios, "uz")
        assertEquals("uz-1", selectedAudio?.id)
        assertFalse(updatedAudio[0].isSelected)
        assertTrue(updatedAudio[1].isSelected)
    }
}
