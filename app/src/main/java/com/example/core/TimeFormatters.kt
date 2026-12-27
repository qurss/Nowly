package com.example.core

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object TimeFormatters {
    fun relativeTime(timestamp: Timestamp?, nowMs: Long = System.currentTimeMillis()): String {
        val ms = timestamp?.toDate()?.time ?: return "Just now"
        val diff = (nowMs - ms).coerceAtLeast(0L)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days == 1L -> "Yesterday"
            days < 7 -> "${days}d ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(ms))
        }
    }

    fun clockTime(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return ""
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
    }

    fun dateHeader(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Today"
        val nowMs = System.currentTimeMillis()
        val diffDays = TimeUnit.MILLISECONDS.toDays((nowMs - date.time).coerceAtLeast(0L))
        return when (diffDays) {
            0L -> "Today"
            1L -> "Yesterday"
            else -> SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(date)
        }
    }

    fun formatMinutesOfDay(minutesOfDay: Int): String {
        val safe = minutesOfDay.coerceIn(0, 1439)
        val h = safe / 60
        val m = safe % 60
        return String.format(Locale.getDefault(), "%02d:%02d", h, m)
    }

    fun formatDurationMs(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.getDefault(), "%d:%02d", mins, secs)
    }

    fun formatRemaining(deadlineMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val rem = deadlineMs - nowMs
        if (rem <= 0L) return "Expired"
        val mins = TimeUnit.MILLISECONDS.toMinutes(rem)
        val secs = TimeUnit.MILLISECONDS.toSeconds(rem) % 60L
        return if (mins > 0) "${mins}m ${secs}s left" else "${secs}s left"
    }
}
