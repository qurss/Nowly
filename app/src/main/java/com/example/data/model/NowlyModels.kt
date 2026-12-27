package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AudienceType(val key: String, val label: String, val subtitle: String) {
    MUTUALS("mutuals", "Mutual followers", "Default: people who follow you back"),
    FRIENDS("friends", "Friends only", "Accepted friends list"),
    SELECTED("selected", "Selected people", "Choose specific individuals"),
    PRIVATE("private", "Only me", "Private personal log");

    companion object {
        fun fromKey(raw: String?): AudienceType =
            entries.firstOrNull { it.key == raw } ?: MUTUALS
    }
}

enum class CheckInStatus(val key: String) {
    RESPONDED("responded"),
    SKIPPED("skipped"),
    NOT_RESPONDED("not_responded");

    companion object {
        fun fromKey(raw: String?): CheckInStatus =
            entries.firstOrNull { it.key == raw } ?: RESPONDED
    }
}

enum class NotificationSoundPreset(val key: String, val label: String) {
    DEFAULT("default", "Default tone"),
    GENTLE("gentle", "Gentle chime"),
    BRIGHT("bright", "Bright pop"),
    SILENT("silent", "Silent");

    companion object {
        fun fromKey(raw: String?): NotificationSoundPreset =
            entries.firstOrNull { it.key == raw } ?: GENTLE
    }
}

enum class DarkModePreference(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(raw: String?): DarkModePreference =
            entries.firstOrNull { it.key == raw } ?: SYSTEM
    }
}

enum class FriendRequestStatus(val key: String) {
    PENDING("pending"),
    ACCEPTED("accepted"),
    DECLINED("declined"),
    CANCELLED("cancelled");

    companion object {
        fun fromKey(raw: String?): FriendRequestStatus =
            entries.firstOrNull { it.key == raw } ?: PENDING
    }
}

enum class MessageKind(val key: String) {
    TEXT("text"),
    PHOTO("photo"),
    VOICE("voice");

    companion object {
        fun fromKey(raw: String?): MessageKind =
            entries.firstOrNull { it.key == raw } ?: TEXT
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val username: String = "",
    val displayName: String = "",
    val bio: String = "",
    val avatarBase64: String? = null,
    val avatarColorHex: String = "#FF5A3C",
    val privateAccount: Boolean = false,
    val lastCheckInAt: Timestamp? = null,
    val lastCheckInSummary: String? = null,
    val pendingPromptDeadlineAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PrivateUserSettings(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String? = null,
    val randomCheckInsEnabled: Boolean = true,
    val randomPerDay: Long = 3L,
    val fixedIntervalEnabled: Boolean = false,
    val intervalMinutes: Long = 180L,
    val activeStartMinutes: Long = 540L,   // 09:00
    val activeEndMinutes: Long = 1260L,    // 21:00
    val quietHoursEnabled: Boolean = true,
    val quietStartMinutes: Long = 1320L,   // 22:00
    val quietEndMinutes: Long = 480L,      // 08:00
    val activeDays: List<Long> = listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L), // Mon=1 .. Sun=7
    val customTimesMinutes: List<Long> = listOf(600L, 900L, 1140L),  // 10:00, 15:00, 19:00
    val notificationSound: String = "gentle",
    val vibrationEnabled: Boolean = true,
    val defaultAudience: String = "mutuals",
    val selectedFriendUids: List<String> = emptyList(),
    val darkModePreference: String = "system",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FollowEdge(
    @DocumentId val id: String = "",
    val followerId: String = "",
    val followedId: String = "",
    val participants: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FriendRequest(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val participants: List<String> = emptyList(),
    val status: String = "pending",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Friendship(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CheckIn(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val promptId: String = "",
    val status: String = "responded",
    val emoji: String? = null,
    val text: String? = null,
    val mediaId: String? = null,
    val audienceType: String = "mutuals",
    val allowedViewerUids: List<String> = emptyList(),
    val promptedAt: Timestamp? = null,
    val deadlineAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MediaItem(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val kind: String = "photo",
    val mimeType: String = "image/jpeg",
    val dataBase64: String = "",
    val durationMs: Long = 0L,
    val allowedViewerUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val kind: String = "direct",
    val title: String? = null,
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val createdBy: String = "",
    val lastMessageText: String? = null,
    val lastMessageKind: String? = null,
    val lastMessageSenderId: String? = null,
    val lastMessageAt: Timestamp? = null,
    val readByUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val kind: String = "text",
    val text: String? = null,
    val mediaId: String? = null,
    val voiceDurationMs: Long = 0L,
    val readByUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BlockRecord(
    @DocumentId val id: String = "",
    val blockerId: String = "",
    val blockedId: String = "",
    val participants: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ReportRecord(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val reportedUid: String = "",
    val reason: String = "",
    val details: String? = null,
    val checkinId: String? = null,
    val status: String = "submitted",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class PendingPrompt(
    val promptId: String,
    val promptedAtMs: Long,
    val deadlineAtMs: Long,
)

data class ActivityOption(
    val emoji: String,
    val label: String,
)

object CheckInActivityPresets {
    val options = listOf(
        ActivityOption("☕", "Coffee"),
        ActivityOption("💻", "Working"),
        ActivityOption("📚", "Studying"),
        ActivityOption("🚶", "Walking"),
        ActivityOption("🏃", "Workout"),
        ActivityOption("🍳", "Cooking"),
        ActivityOption("🍽️", "Eating"),
        ActivityOption("🎧", "Music"),
        ActivityOption("🎬", "Watching"),
        ActivityOption("🎮", "Gaming"),
        ActivityOption("🛋️", "Chilling"),
        ActivityOption("🚗", "Commute"),
        ActivityOption("🛒", "Errands"),
        ActivityOption("😴", "Napping"),
        ActivityOption("🎨", "Creating"),
        ActivityOption("🌿", "Outdoors"),
        ActivityOption("🧑‍🤝‍🧑", "Hanging out"),
        ActivityOption("📞", "On a call"),
        ActivityOption("📖", "Reading"),
        ActivityOption("✨", "Vibing"),
    )
}
