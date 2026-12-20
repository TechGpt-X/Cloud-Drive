package com.cloudgallery.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class UserPreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun unifiedGallery_defaults_to_off_and_persists_changes() = runBlocking {
        val prefsFile = File(tempFolder.newFolder(), "test_prefs.preferences_pb")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1) { prefsFile }
        val repo1 = UserPreferencesRepository(ds1)

        val initial = repo1.preferences.first()
        assertFalse("Unified Gallery MUST default to OFF", initial.unifiedGalleryEnabled)
        assertEquals(3, initial.gridColumns)

        repo1.setUnifiedGalleryEnabled(true)
        repo1.setGridColumns(4)
        assertTrue(repo1.preferences.first().unifiedGalleryEnabled)
        assertEquals(4, repo1.preferences.first().gridColumns)
        scope1.coroutineContext.job.cancelAndJoin()

        // Re-open DataStore on the same backing file to verify restart persistence
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds2 = PreferenceDataStoreFactory.create(scope = scope2) { prefsFile }
        val repo2 = UserPreferencesRepository(ds2)
        val restored = repo2.preferences.first()
        assertTrue(restored.unifiedGalleryEnabled)
        assertEquals(4, restored.gridColumns)
        scope2.coroutineContext.job.cancelAndJoin()
    }
}
