package com.example.quicklock.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun emitsDefaultSettingsWhenStoreIsEmpty() = runTest {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.root, "empty.preferences_pb") }
        )
        val repository = SettingsRepository(dataStore)

        assertEquals(QuickLockSettings(), repository.settingsFlow.first())
    }

    @Test
    fun persistsSanitizedSettingsUpdates() = runTest {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.root, "updates.preferences_pb") }
        )
        val repository = SettingsRepository(dataStore)

        repository.updateSettings {
            it.copy(
                edgeGestureEnabled = false,
                edgeSide = EdgeSide.BOTH,
                verticalPositionFraction = 0.6f,
                triggerHeightDp = 260,
                triggerWidthDp = 12,
                holdDurationMs = 430L,
                debugHighlightEnabled = true,
                hideInLandscape = false,
                doubleTapTimeoutMs = 350L
            )
        }

        val saved = repository.settingsFlow.first()
        assertEquals(false, saved.edgeGestureEnabled)
        assertEquals(EdgeSide.BOTH, saved.edgeSide)
        assertEquals(0.6f, saved.verticalPositionFraction, 0.0001f)
        assertEquals(200, saved.triggerHeightDp)
        assertEquals(12, saved.triggerWidthDp)
        assertEquals(450L, saved.holdDurationMs)
        assertEquals(true, saved.debugHighlightEnabled)
        assertEquals(false, saved.hideInLandscape)
        assertEquals(350L, saved.doubleTapTimeoutMs)
    }

    @Test
    fun fallsBackToRightEdgeWhenStoredEdgeSideIsCorrupt() = runTest {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tempFolder.root, "corrupt.preferences_pb") }
        )
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("edge_side")] = "INVALID_VALUE"
        }
        val repository = SettingsRepository(dataStore)

        assertEquals(EdgeSide.RIGHT, repository.settingsFlow.first().edgeSide)
    }
}
