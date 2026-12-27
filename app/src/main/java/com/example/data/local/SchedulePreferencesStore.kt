package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.PendingPrompt
import com.example.data.model.PrivateUserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.nowlyDataStore: DataStore<Preferences> by preferencesDataStore(name = "nowly_prefs")

class SchedulePreferencesStore(private val context: Context) {
    private object Keys {
        val RANDOM_ENABLED = booleanPreferencesKey("random_enabled")
        val RANDOM_PER_DAY = intPreferencesKey("random_per_day")
        val FIXED_ENABLED = booleanPreferencesKey("fixed_enabled")
        val INTERVAL_MINUTES = intPreferencesKey("interval_minutes")
        val ACTIVE_START = intPreferencesKey("active_start_min")
        val ACTIVE_END = intPreferencesKey("active_end_min")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        val QUIET_START = intPreferencesKey("quiet_start_min")
        val QUIET_END = intPreferencesKey("quiet_end_min")
        val ACTIVE_DAYS = stringPreferencesKey("active_days_csv")
        val CUSTOM_TIMES = stringPreferencesKey("custom_times_csv")
        val SOUND = stringPreferencesKey("notification_sound")
        val VIBRATION = booleanPreferencesKey("vibration_enabled")
        val DARK_MODE = stringPreferencesKey("dark_mode_pref")
        val LAST_PROMPTED_MS = longPreferencesKey("last_prompted_ms")
        val NEXT_SCHEDULED_MS = longPreferencesKey("next_scheduled_ms")
        val PENDING_PROMPT_ID = stringPreferencesKey("pending_prompt_id")
        val PENDING_PROMPTED_MS = longPreferencesKey("pending_prompted_ms")
        val PENDING_DEADLINE_MS = longPreferencesKey("pending_deadline_ms")
        val HANDLED_PROMPT_IDS = stringPreferencesKey("handled_prompt_ids")
    }

    val darkModeFlow: Flow<String> = context.nowlyDataStore.data.map { prefs ->
        prefs[Keys.DARK_MODE] ?: "system"
    }

    val pendingPromptFlow: Flow<PendingPrompt?> = context.nowlyDataStore.data.map { prefs ->
        val id = prefs[Keys.PENDING_PROMPT_ID].orEmpty()
        val prompted = prefs[Keys.PENDING_PROMPTED_MS] ?: 0L
        val deadline = prefs[Keys.PENDING_DEADLINE_MS] ?: 0L
        if (id.isNotBlank() && deadline > 0L) PendingPrompt(id, prompted, deadline) else null
    }

    val nextScheduledAtFlow: Flow<Long> = context.nowlyDataStore.data.map { prefs ->
        prefs[Keys.NEXT_SCHEDULED_MS] ?: 0L
    }

    suspend fun saveFromSettings(settings: PrivateUserSettings) {
        context.nowlyDataStore.edit { prefs ->
            prefs[Keys.RANDOM_ENABLED] = settings.randomCheckInsEnabled
            prefs[Keys.RANDOM_PER_DAY] = settings.randomPerDay.toInt()
            prefs[Keys.FIXED_ENABLED] = settings.fixedIntervalEnabled
            prefs[Keys.INTERVAL_MINUTES] = settings.intervalMinutes.toInt()
            prefs[Keys.ACTIVE_START] = settings.activeStartMinutes.toInt()
            prefs[Keys.ACTIVE_END] = settings.activeEndMinutes.toInt()
            prefs[Keys.QUIET_ENABLED] = settings.quietHoursEnabled
            prefs[Keys.QUIET_START] = settings.quietStartMinutes.toInt()
            prefs[Keys.QUIET_END] = settings.quietEndMinutes.toInt()
            prefs[Keys.ACTIVE_DAYS] = settings.activeDays.joinToString(",")
            prefs[Keys.CUSTOM_TIMES] = settings.customTimesMinutes.joinToString(",")
            prefs[Keys.SOUND] = settings.notificationSound
            prefs[Keys.VIBRATION] = settings.vibrationEnabled
            prefs[Keys.DARK_MODE] = settings.darkModePreference
        }
    }

    suspend fun loadScheduleSnapshot(): LocalScheduleConfig {
        val prefs = context.nowlyDataStore.data.first()
        val days = prefs[Keys.ACTIVE_DAYS]
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.filter { it in 1..7 }
            ?.ifEmpty { null }
            ?: listOf(1, 2, 3, 4, 5, 6, 7)
        val customTimes = prefs[Keys.CUSTOM_TIMES]
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.filter { it in 0..1439 }
            ?: emptyList()
        return LocalScheduleConfig(
            randomCheckInsEnabled = prefs[Keys.RANDOM_ENABLED] ?: true,
            randomPerDay = prefs[Keys.RANDOM_PER_DAY] ?: 3,
            fixedIntervalEnabled = prefs[Keys.FIXED_ENABLED] ?: false,
            intervalMinutes = prefs[Keys.INTERVAL_MINUTES] ?: 180,
            activeStartMinutes = prefs[Keys.ACTIVE_START] ?: 540,
            activeEndMinutes = prefs[Keys.ACTIVE_END] ?: 1260,
            quietHoursEnabled = prefs[Keys.QUIET_ENABLED] ?: true,
            quietStartMinutes = prefs[Keys.QUIET_START] ?: 1320,
            quietEndMinutes = prefs[Keys.QUIET_END] ?: 480,
            activeDays = days,
            customTimesMinutes = customTimes,
            notificationSound = prefs[Keys.SOUND] ?: "gentle",
            vibrationEnabled = prefs[Keys.VIBRATION] ?: true,
            lastPromptedMs = prefs[Keys.LAST_PROMPTED_MS] ?: 0L,
            nextScheduledMs = prefs[Keys.NEXT_SCHEDULED_MS] ?: 0L,
        )
    }

    suspend fun setDarkMode(mode: String) {
        context.nowlyDataStore.edit { it[Keys.DARK_MODE] = mode }
    }

    suspend fun recordNextScheduledAt(timeMs: Long) {
        context.nowlyDataStore.edit { it[Keys.NEXT_SCHEDULED_MS] = timeMs }
    }

    suspend fun recordPendingPrompt(prompt: PendingPrompt) {
        context.nowlyDataStore.edit { prefs ->
            prefs[Keys.PENDING_PROMPT_ID] = prompt.promptId
            prefs[Keys.PENDING_PROMPTED_MS] = prompt.promptedAtMs
            prefs[Keys.PENDING_DEADLINE_MS] = prompt.deadlineAtMs
            prefs[Keys.LAST_PROMPTED_MS] = prompt.promptedAtMs
        }
    }

    suspend fun markPromptHandled(promptId: String) {
        context.nowlyDataStore.edit { prefs ->
            if (prefs[Keys.PENDING_PROMPT_ID] == promptId) {
                prefs.remove(Keys.PENDING_PROMPT_ID)
                prefs.remove(Keys.PENDING_PROMPTED_MS)
                prefs.remove(Keys.PENDING_DEADLINE_MS)
            }
            val existing = prefs[Keys.HANDLED_PROMPT_IDS]
                ?.split(",")
                ?.filter { it.isNotBlank() }
                ?.toMutableList() ?: mutableListOf()
            if (!existing.contains(promptId)) {
                existing.add(promptId)
                prefs[Keys.HANDLED_PROMPT_IDS] = existing.takeLast(40).joinToString(",")
            }
        }
    }

    suspend fun isPromptHandled(promptId: String): Boolean {
        val prefs = context.nowlyDataStore.data.first()
        return prefs[Keys.HANDLED_PROMPT_IDS]?.split(",")?.contains(promptId) == true
    }

    suspend fun clearAll() {
        context.nowlyDataStore.edit { it.clear() }
    }
}

data class LocalScheduleConfig(
    val randomCheckInsEnabled: Boolean = true,
    val randomPerDay: Int = 3,
    val fixedIntervalEnabled: Boolean = false,
    val intervalMinutes: Int = 180,
    val activeStartMinutes: Int = 540,
    val activeEndMinutes: Int = 1260,
    val quietHoursEnabled: Boolean = true,
    val quietStartMinutes: Int = 1320,
    val quietEndMinutes: Int = 480,
    val activeDays: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val customTimesMinutes: List<Int> = emptyList(),
    val notificationSound: String = "gentle",
    val vibrationEnabled: Boolean = true,
    val lastPromptedMs: Long = 0L,
    val nextScheduledMs: Long = 0L,
)
