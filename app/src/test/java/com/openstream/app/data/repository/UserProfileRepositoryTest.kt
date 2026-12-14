package com.openstream.app.data.repository

import com.openstream.app.domain.model.UserProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UserProfileRepositoryTest {

    private lateinit var repository: UserProfileRepositoryImpl

    @Before
    fun setup() {
        // InMemory testing mode
        repository = UserProfileRepositoryImpl(context = null)
    }

    @Test
    fun defaultProfile_isInitializedOnStart() = runTest {
        val profiles = repository.profiles.first()
        assertEquals(1, profiles.size)
        val defaultProfile = profiles.first()
        assertTrue(defaultProfile.isDefault)
        assertEquals(UserProfile.DEFAULT_PROFILE_ID, defaultProfile.id)
        assertEquals("reel", defaultProfile.avatarId)
    }

    @Test
    fun createProfile_addsNewProfileToList() = runTest {
        val created = repository.createProfile(
            name = "Film Noir Fan",
            avatarId = "camera",
            preferredGenres = listOf("Film Noir", "Mystery")
        )

        assertNotNull(created.id)
        assertEquals("Film Noir Fan", created.name)
        assertEquals("camera", created.avatarId)
        assertFalse(created.isDefault)

        val allProfiles = repository.profiles.first()
        assertEquals(2, allProfiles.size)
        assertTrue(allProfiles.any { it.id == created.id })
    }

    @Test
    fun switchProfile_changesActiveProfile() = runTest {
        val second = repository.createProfile(
            name = "Silent Fan",
            avatarId = "projector"
        )

        assertEquals(UserProfile.DEFAULT_PROFILE_ID, repository.activeProfileId.first())

        repository.switchProfile(second.id)
        assertEquals(second.id, repository.activeProfileId.first())
        val active = repository.activeProfile.first()
        assertEquals("Silent Fan", active.name)
    }

    @Test
    fun deleteProfile_preventsDeletingLastProfile() = runTest {
        val initialProfiles = repository.profiles.first()
        assertEquals(1, initialProfiles.size)

        // Attempting to delete the only profile should fail and return false
        val deleted = repository.deleteProfile(initialProfiles.first().id)
        assertFalse(deleted)
        assertEquals(1, repository.profiles.first().size)
    }

    @Test
    fun deleteProfile_whenMultipleExist_deletesSuccessfully() = runTest {
        val second = repository.createProfile(name = "Temp User", avatarId = "star")
        assertEquals(2, repository.profiles.first().size)

        val deleted = repository.deleteProfile(second.id)
        assertTrue(deleted)
        assertEquals(1, repository.profiles.first().size)
    }

    @Test
    fun switchProfile_ignoresUnknownIdAndReactsToValidSwitch() = runTest {
        val second = repository.createProfile(name = "Cinema Buff", avatarId = "clapper")

        // Unknown ID must not corrupt active profile
        repository.switchProfile("non-existent-id")
        assertEquals(UserProfile.DEFAULT_PROFILE_ID, repository.activeProfileId.first())
        assertEquals(UserProfile.DEFAULT_PROFILE_ID, repository.activeProfile.first().id)

        // Valid ID reactively updates both activeProfileId and activeProfile
        repository.switchProfile(second.id)
        assertEquals(second.id, repository.activeProfileId.first())
        assertEquals("Cinema Buff", repository.activeProfile.first().name)
    }

    @Test
    fun deleteActiveProfile_fallsBackToRemainingProfile() = runTest {
        val second = repository.createProfile(name = "Temporary", avatarId = "popcorn")
        repository.switchProfile(second.id)
        assertEquals(second.id, repository.activeProfile.first().id)

        val deleted = repository.deleteProfile(second.id)
        assertTrue(deleted)
        assertEquals(UserProfile.DEFAULT_PROFILE_ID, repository.activeProfileId.first())
        assertEquals(UserProfile.DEFAULT_PROFILE_ID, repository.activeProfile.first().id)
    }

    @Test
    fun updateProfile_persistsModifiedFields() = runTest {
        val second = repository.createProfile(name = "Old Name", avatarId = "star")
        repository.updateProfile(second.copy(name = "New Name", avatarId = "camera"))

        val updated = repository.profiles.first().first { it.id == second.id }
        assertEquals("New Name", updated.name)
        assertEquals("camera", updated.avatarId)
    }

    @Test
    fun getCurrentProfiles_recoversDefaultProfileOnCorruptOrEmptyJson() {
        val fromCorrupt = repository.getCurrentProfiles("{not-valid-json")
        assertEquals(1, fromCorrupt.size)
        assertEquals(UserProfile.DEFAULT_PROFILE_ID, fromCorrupt.first().id)

        val fromEmptyArray = repository.getCurrentProfiles("[]")
        assertEquals(1, fromEmptyArray.size)
        assertEquals(UserProfile.DEFAULT_PROFILE_ID, fromEmptyArray.first().id)
    }

    @Test
    fun deleteProfile_invokesOnProfileDeletedOnlyWhenDeletionSucceeds() = runTest {
        val deletedIds = mutableListOf<String>()
        val repoWithCallback = UserProfileRepositoryImpl(
            context = null,
            onProfileDeleted = { deletedIds.add(it) }
        )

        // Last profile cannot be deleted -> callback must NOT fire
        assertFalse(repoWithCallback.deleteProfile(UserProfile.DEFAULT_PROFILE_ID))
        assertTrue(deletedIds.isEmpty())

        // Deleting non-existent ID when multiple exist -> callback must NOT fire
        val second = repoWithCallback.createProfile(name = "Second", avatarId = "star")
        assertFalse(repoWithCallback.deleteProfile("missing-id"))
        assertTrue(deletedIds.isEmpty())

        // Valid deletion -> callback fires exactly once with deleted ID
        assertTrue(repoWithCallback.deleteProfile(second.id))
        assertEquals(listOf(second.id), deletedIds)
    }
}
