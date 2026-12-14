package com.openstream.app.feature.settings

import com.openstream.app.core.localization.AppLanguage
import com.openstream.app.fake.TestUserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var testPrefs: TestUserPreferencesRepository
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        testPrefs = TestUserPreferencesRepository(initialLanguage = AppLanguage.ENGLISH)
        viewModel = SettingsViewModel(testPrefs)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun defaultLanguage_isEnglish() {
        assertEquals(AppLanguage.ENGLISH, viewModel.currentLanguage.value)
    }

    @Test
    fun onLanguageSelected_updatesRepository() = runTest(testDispatcher) {
        viewModel.onLanguageSelected(AppLanguage.UZBEK)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(AppLanguage.UZBEK, testPrefs.selectedLanguage.first())
    }

    @Test
    fun settingsAndProfileViewModels_shareSingleUserProfileRepositorySourceOfTruth() = runTest(testDispatcher) {
        val profileRepo = com.openstream.app.data.repository.UserProfileRepositoryImpl(
            context = null,
            ioDispatcher = testDispatcher
        )
        val settingsVm = SettingsViewModel(testPrefs, profileRepo)
        val profileVm = com.openstream.app.feature.profile.ProfileViewModel(profileRepo)

        // Create via SettingsViewModel -> visible in repository & ProfileViewModel
        settingsVm.createProfile(name = "Archive Fan", avatarId = "projector", preferredGenres = listOf("Drama"))
        testDispatcher.scheduler.advanceUntilIdle()

        val profiles = profileRepo.profiles.first()
        assertEquals(2, profiles.size)
        val created = profiles.first { it.name == "Archive Fan" }

        // Switch via ProfileViewModel -> reflected in repository activeProfile
        profileVm.switchProfile(created.id)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(created.id, profileRepo.activeProfile.first().id)

        // Update via SettingsViewModel -> reflected in repository
        settingsVm.updateProfile(created.copy(name = "Noir Collector"))
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("Noir Collector", profileRepo.activeProfile.first().name)

        // Delete via SettingsViewModel -> falls back to default profile
        settingsVm.deleteProfile(created.id)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, profileRepo.profiles.first().size)
        assertEquals(com.openstream.app.domain.model.UserProfile.DEFAULT_PROFILE_ID, profileRepo.activeProfile.first().id)
    }
}
