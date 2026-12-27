package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.NotificationSoundPreset

object NotificationHelper {
    const val EXTRA_OPEN_CHECKIN = "nowly_open_checkin"
    const val EXTRA_PROMPT_ID = "nowly_prompt_id"
    const val EXTRA_DEADLINE_MS = "nowly_deadline_ms"
    const val EXTRA_OPEN_CHAT_ID = "nowly_open_chat_id"

    private const val CHECKIN_NOTIFICATION_ID = 1001
    private const val MESSAGE_NOTIFICATION_BASE_ID = 2000

    private const val CHANNEL_CHECKIN_DEFAULT = "nowly_checkin_default"
    private const val CHANNEL_CHECKIN_GENTLE = "nowly_checkin_gentle"
    private const val CHANNEL_CHECKIN_BRIGHT = "nowly_checkin_bright"
    private const val CHANNEL_CHECKIN_SILENT = "nowly_checkin_silent"
    private const val CHANNEL_MESSAGES = "nowly_messages"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channels = listOf(
            NotificationChannel(
                CHANNEL_CHECKIN_DEFAULT,
                "Check-ins (Default)",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Spontaneous Nowly activity check-in prompts"
                enableVibration(true)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), audioAttrs)
            },
            NotificationChannel(
                CHANNEL_CHECKIN_GENTLE,
                "Check-ins (Gentle chime)",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Gentle reminder for spontaneous check-ins"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 120, 120, 120)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), audioAttrs)
            },
            NotificationChannel(
                CHANNEL_CHECKIN_BRIGHT,
                "Check-ins (Bright pop)",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Upbeat alert for spontaneous check-ins"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 80, 70, 80, 70, 140)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), audioAttrs)
            },
            NotificationChannel(
                CHANNEL_CHECKIN_SILENT,
                "Check-ins (Silent)",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Silent check-in prompts"
                enableVibration(false)
                setSound(null, null)
            },
            NotificationChannel(
                CHANNEL_MESSAGES,
                context.getString(R.string.notification_channel_messages),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Direct and group message alerts"
                enableVibration(true)
            },
        )
        channels.forEach { nm.createNotificationChannel(it) }
    }

    private fun channelForPreset(preset: NotificationSoundPreset, vibrationEnabled: Boolean): String {
        return when (preset) {
            NotificationSoundPreset.SILENT -> CHANNEL_CHECKIN_SILENT
            NotificationSoundPreset.DEFAULT -> CHANNEL_CHECKIN_DEFAULT
            NotificationSoundPreset.BRIGHT -> CHANNEL_CHECKIN_BRIGHT
            NotificationSoundPreset.GENTLE -> CHANNEL_CHECKIN_GENTLE
        }.let { if (!vibrationEnabled && preset == NotificationSoundPreset.SILENT) CHANNEL_CHECKIN_SILENT else it }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun showCheckInPrompt(
        context: Context,
        promptId: String,
        deadlineMs: Long,
        soundPresetKey: String,
        vibrationEnabled: Boolean,
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannels(context)
        val preset = NotificationSoundPreset.fromKey(soundPresetKey)
        val channelId = channelForPreset(preset, vibrationEnabled)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CHECKIN, true)
            putExtra(EXTRA_PROMPT_ID, promptId)
            putExtra(EXTRA_DEADLINE_MS, deadlineMs)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            CHECKIN_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_nowly_notification)
            .setContentTitle("What are you doing right now?")
            .setContentText("Tap to share a quick emoji, note, or photo — or skip.")
            .setColor(0xFFFF5A3C.toInt())
            .setPriority(
                if (preset == NotificationSoundPreset.SILENT) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_HIGH
            )
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .addAction(
                R.drawable.ic_nowly_notification,
                "Respond now",
                pendingIntent,
            )

        if (!vibrationEnabled) {
            builder.setVibrate(longArrayOf(0L))
        }

        return try {
            NotificationManagerCompat.from(context).notify(CHECKIN_NOTIFICATION_ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun showMessageNotification(
        context: Context,
        conversationId: String,
        senderName: String,
        preview: String,
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CHAT_ID, conversationId)
        }
        val reqCode = (conversationId.hashCode() and 0x7FFF) + MESSAGE_NOTIFICATION_BASE_ID
        val pendingIntent = PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_nowly_notification)
            .setContentTitle(senderName)
            .setContentText(preview)
            .setColor(0xFF4F46E5.toInt())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(reqCode, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelCheckInPrompt(context: Context) {
        NotificationManagerCompat.from(context).cancel(CHECKIN_NOTIFICATION_ID)
    }
}
