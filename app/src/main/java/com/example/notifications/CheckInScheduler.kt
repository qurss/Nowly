package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.local.LocalScheduleConfig
import com.example.data.local.SchedulePreferencesStore
import com.example.data.model.PendingPrompt
import java.util.Calendar
import java.util.UUID
import kotlin.random.Random

/**
 * Dual scheduling engine combining:
 * 1) Random spontaneous check-ins within daily active hours
 * 2) User-defined fixed interval and/or custom notification times
 * while strictly honoring active days, quiet hours, and minimum cooldown duplicate prevention.
 */
object CheckInScheduler {
    private const val ALARM_REQUEST_CODE = 4401
    private const val MIN_COOLDOWN_MS = 25 * 60 * 1000L
    const val PROMPT_DEADLINE_MS = 20 * 60 * 1000L

    fun isInQuietHours(minutesOfDay: Int, config: LocalScheduleConfig): Boolean {
        if (!config.quietHoursEnabled) return false
        val start = config.quietStartMinutes
        val end = config.quietEndMinutes
        return if (start == end) {
            false
        } else if (start < end) {
            minutesOfDay in start until end
        } else {
            // Overnight window (e.g. 22:00 -> 08:00)
            minutesOfDay >= start || minutesOfDay < end
        }
    }

    fun isInActiveWindow(minutesOfDay: Int, config: LocalScheduleConfig): Boolean {
        val start = config.activeStartMinutes
        val end = config.activeEndMinutes
        return if (start == end) {
            true
        } else if (start < end) {
            minutesOfDay in start..end
        } else {
            minutesOfDay >= start || minutesOfDay <= end
        }
    }

    fun isoDayOfWeek(cal: Calendar): Int {
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
    }

    fun computeNextTriggerMs(
        config: LocalScheduleConfig,
        nowMs: Long = System.currentTimeMillis(),
        random: Random = Random.Default,
    ): Long? {
        if (!config.randomCheckInsEnabled && !config.fixedIntervalEnabled && config.customTimesMinutes.isEmpty()) {
            return null
        }
        val earliestAllowed = maxOf(nowMs + 60_000L, config.lastPromptedMs + MIN_COOLDOWN_MS)
        val candidates = mutableListOf<Long>()

        // Candidate 1: Random spontaneous slot within active hours (up to 7 days ahead)
        if (config.randomCheckInsEnabled) {
            val windowLength = ((config.activeEndMinutes - config.activeStartMinutes).let {
                if (it <= 0) it + 1440 else it
            }).coerceAtLeast(60)
            val perDay = config.randomPerDay.coerceIn(1, 12)
            val spacingMin = (windowLength / perDay).coerceAtLeast(30)
            val randomDelayMin = random.nextInt(
                from = (spacingMin * 0.4).toInt().coerceAtLeast(25),
                until = (spacingMin * 1.2).toInt().coerceAtLeast(35),
            )
            findNextValidTime(earliestAllowed + randomDelayMin * 60_000L, config)?.let {
                candidates.add(it)
            }
        }

        // Candidate 2: Fixed user-defined interval
        if (config.fixedIntervalEnabled) {
            val intervalMs = config.intervalMinutes.coerceIn(30, 720) * 60_000L
            val base = if (config.lastPromptedMs > 0L) config.lastPromptedMs + intervalMs else nowMs + intervalMs
            findNextValidTime(maxOf(earliestAllowed, base), config)?.let {
                candidates.add(it)
            }
        }

        // Candidate 3: Custom scheduled times across next 7 days
        if (config.customTimesMinutes.isNotEmpty()) {
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            for (dayOffset in 0..7) {
                val dayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, dayOffset) }
                if (isoDayOfWeek(dayCal) !in config.activeDays) continue
                for (mins in config.customTimesMinutes.sorted()) {
                    val slotCal = (dayCal.clone() as Calendar).apply {
                        set(Calendar.HOUR_OF_DAY, mins / 60)
                        set(Calendar.MINUTE, mins % 60)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val t = slotCal.timeInMillis
                    if (t >= earliestAllowed && !isInQuietHours(mins, config)) {
                        candidates.add(t)
                        break
                    }
                }
            }
        }

        return candidates.minOrNull()
    }

    private fun findNextValidTime(startMs: Long, config: LocalScheduleConfig): Long? {
        val cal = Calendar.getInstance().apply {
            timeInMillis = startMs
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // Step forward up to 7 days in 15-minute increments to find first active non-quiet slot
        repeat(7 * 24 * 4) {
            val day = isoDayOfWeek(cal)
            val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            if (day in config.activeDays && isInActiveWindow(mins, config) && !isInQuietHours(mins, config)) {
                return cal.timeInMillis
            }
            cal.add(Calendar.MINUTE, 15)
        }
        return null
    }

    suspend fun rescheduleNext(context: Context): Long? {
        val store = SchedulePreferencesStore(context.applicationContext)
        val config = store.loadScheduleSnapshot()
        val nextMs = computeNextTriggerMs(config)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return null
        val pendingIntent = buildAlarmPendingIntent(context)

        if (nextMs == null) {
            alarmManager.cancel(pendingIntent)
            store.recordNextScheduledAt(0L)
            return null
        }

        alarmManager.cancel(pendingIntent)
        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                nextMs,
                pendingIntent,
            )
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, nextMs, pendingIntent)
        }
        store.recordNextScheduledAt(nextMs)
        return nextMs
    }

    suspend fun triggerImmediatePromptForUser(context: Context): PendingPrompt {
        val store = SchedulePreferencesStore(context.applicationContext)
        val config = store.loadScheduleSnapshot()
        val now = System.currentTimeMillis()
        val prompt = PendingPrompt(
            promptId = "p_${now}_${UUID.randomUUID().toString().take(6)}",
            promptedAtMs = now,
            deadlineAtMs = now + PROMPT_DEADLINE_MS,
        )
        store.recordPendingPrompt(prompt)
        NotificationHelper.showCheckInPrompt(
            context = context,
            promptId = prompt.promptId,
            deadlineMs = prompt.deadlineAtMs,
            soundPresetKey = config.notificationSound,
            vibrationEnabled = config.vibrationEnabled,
        )
        rescheduleNext(context)
        return prompt
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context.applicationContext, CheckInReminderReceiver::class.java)
        return PendingIntent.getBroadcast(
            context.applicationContext,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
