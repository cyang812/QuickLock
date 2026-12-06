package com.example.quicklock.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.quickLockDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "quicklock_settings"
)

class SettingsRepository(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(context.applicationContext.quickLockDataStore)

    val settingsFlow: Flow<QuickLockSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toQuickLockSettings() }

    suspend fun updateSettings(transform: (QuickLockSettings) -> QuickLockSettings) {
        dataStore.edit { prefs ->
            val current = prefs.toQuickLockSettings()
            val updated = transform(current).sanitized()
            prefs[KEY_EDGE_GESTURE_ENABLED] = updated.edgeGestureEnabled
            prefs[KEY_EDGE_SIDE] = updated.edgeSide.name
            prefs[KEY_VERTICAL_POSITION] = updated.verticalPositionFraction
            prefs[KEY_TRIGGER_HEIGHT_DP] = updated.triggerHeightDp
            prefs[KEY_TRIGGER_WIDTH_DP] = updated.triggerWidthDp
            prefs[KEY_HOLD_DURATION_MS] = updated.holdDurationMs
            prefs[KEY_SWIPE_THRESHOLD_DP] = updated.swipeThresholdDp
            prefs[KEY_DEBUG_HIGHLIGHT] = updated.debugHighlightEnabled
            prefs[KEY_HIDE_IN_LANDSCAPE] = updated.hideInLandscape
            prefs[KEY_DOUBLE_TAP_TIMEOUT_MS] = updated.doubleTapTimeoutMs
        }
    }

    private fun Preferences.toQuickLockSettings(): QuickLockSettings {
        val defaults = QuickLockSettings()
        val storedSide = this[KEY_EDGE_SIDE]?.let { name ->
            EdgeSide.entries.firstOrNull { it.name == name }
        } ?: defaults.edgeSide

        return QuickLockSettings(
            edgeGestureEnabled = this[KEY_EDGE_GESTURE_ENABLED] ?: defaults.edgeGestureEnabled,
            edgeSide = storedSide,
            verticalPositionFraction = this[KEY_VERTICAL_POSITION] ?: defaults.verticalPositionFraction,
            triggerHeightDp = this[KEY_TRIGGER_HEIGHT_DP] ?: defaults.triggerHeightDp,
            triggerWidthDp = this[KEY_TRIGGER_WIDTH_DP] ?: defaults.triggerWidthDp,
            holdDurationMs = this[KEY_HOLD_DURATION_MS] ?: defaults.holdDurationMs,
            swipeThresholdDp = this[KEY_SWIPE_THRESHOLD_DP] ?: defaults.swipeThresholdDp,
            debugHighlightEnabled = this[KEY_DEBUG_HIGHLIGHT] ?: defaults.debugHighlightEnabled,
            hideInLandscape = this[KEY_HIDE_IN_LANDSCAPE] ?: defaults.hideInLandscape,
            doubleTapTimeoutMs = this[KEY_DOUBLE_TAP_TIMEOUT_MS] ?: defaults.doubleTapTimeoutMs
        ).sanitized()
    }

    companion object {
        private val KEY_EDGE_GESTURE_ENABLED = booleanPreferencesKey("edge_gesture_enabled")
        private val KEY_EDGE_SIDE = stringPreferencesKey("edge_side")
        private val KEY_VERTICAL_POSITION = floatPreferencesKey("vertical_position_fraction")
        private val KEY_TRIGGER_HEIGHT_DP = intPreferencesKey("trigger_height_dp")
        private val KEY_TRIGGER_WIDTH_DP = intPreferencesKey("trigger_width_dp")
        private val KEY_HOLD_DURATION_MS = longPreferencesKey("hold_duration_ms")
        private val KEY_SWIPE_THRESHOLD_DP = intPreferencesKey("swipe_threshold_dp")
        private val KEY_DEBUG_HIGHLIGHT = booleanPreferencesKey("debug_highlight_enabled")
        private val KEY_HIDE_IN_LANDSCAPE = booleanPreferencesKey("hide_in_landscape")
        private val KEY_DOUBLE_TAP_TIMEOUT_MS = longPreferencesKey("double_tap_timeout_ms")
    }
}
