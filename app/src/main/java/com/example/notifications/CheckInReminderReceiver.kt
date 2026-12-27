package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.SchedulePreferencesStore
import com.example.data.model.PendingPrompt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

class CheckInReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val store = SchedulePreferencesStore(appContext)
                val config = store.loadScheduleSnapshot()
                val now = System.currentTimeMillis()
                val cal = Calendar.getInstance().apply { timeInMillis = now }
                val day = CheckInScheduler.isoDayOfWeek(cal)
                val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

                // Duplicate and quiet-hours guard
                val cooldownPassed = (now - config.lastPromptedMs) >= 20 * 60 * 1000L
                val allowedNow = day in config.activeDays &&
                    CheckInScheduler.isInActiveWindow(mins, config) &&
                    !CheckInScheduler.isInQuietHours(mins, config) &&
                    cooldownPassed

                if (allowedNow) {
                    val prompt = PendingPrompt(
                        promptId = "p_${now}_${UUID.randomUUID().toString().take(6)}",
                        promptedAtMs = now,
                        deadlineAtMs = now + CheckInScheduler.PROMPT_DEADLINE_MS,
                    )
                    store.recordPendingPrompt(prompt)
                    NotificationHelper.showCheckInPrompt(
                        context = appContext,
                        promptId = prompt.promptId,
                        deadlineMs = prompt.deadlineAtMs,
                        soundPresetKey = config.notificationSound,
                        vibrationEnabled = config.vibrationEnabled,
                    )
                }
                CheckInScheduler.rescheduleNext(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
