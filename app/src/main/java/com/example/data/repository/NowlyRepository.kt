package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.nonNullValues
import com.example.data.model.AudienceType
import com.example.data.model.BlockRecord
import com.example.data.model.CheckIn
import com.example.data.model.CheckInStatus
import com.example.data.model.FollowEdge
import com.example.data.model.FriendRequest
import com.example.data.model.FriendRequestStatus
import com.example.data.model.Friendship
import com.example.data.model.MediaItem
import com.example.data.model.PrivateUserSettings
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

class NowlyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    private val mediaMemoryCache = mutableMapOf<String, MediaItem>()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    // --- Real-time Observers ---

    fun observeMyProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snap -> if (snap.exists()) snap.toObject(UserProfile::class.java, estimate) else null }
            .logIfActive(userId, OperationType.GET, "users/$userId")

    fun observeMySettings(userId: String): Flow<PrivateUserSettings?> =
        db.collection("users").document(userId).collection("private").document("settings")
            .snapshots()
            .map { snap -> if (snap.exists()) snap.toObject(PrivateUserSettings::class.java, estimate) else null }
            .logIfActive(userId, OperationType.GET, "users/$userId/private/settings")

    fun observeFollows(userId: String): Flow<List<FollowEdge>> =
        db.collection("follows")
            .whereArrayContains("participants", userId)
            .snapshots()
            .map { snap -> snap.toObjects(FollowEdge::class.java, estimate) }
            .logIfActive(userId, OperationType.LIST, "follows")

    fun observeFriendRequests(userId: String): Flow<List<FriendRequest>> =
        db.collection("friend_requests")
            .whereArrayContains("participants", userId)
            .snapshots()
            .map { snap -> snap.toObjects(FriendRequest::class.java, estimate) }
            .logIfActive(userId, OperationType.LIST, "friend_requests")

    fun observeFriendships(userId: String): Flow<List<Friendship>> =
        db.collection("friendships")
            .whereArrayContains("memberUids", userId)
            .snapshots()
            .map { snap -> snap.toObjects(Friendship::class.java, estimate) }
            .logIfActive(userId, OperationType.LIST, "friendships")

    fun observeBlocks(userId: String): Flow<List<BlockRecord>> =
        db.collection("blocks")
            .whereArrayContains("participants", userId)
            .snapshots()
            .map { snap -> snap.toObjects(BlockRecord::class.java, estimate) }
            .logIfActive(userId, OperationType.LIST, "blocks")

    fun observeVisibleCheckIns(userId: String): Flow<List<CheckIn>> =
        db.collection("checkins")
            .whereArrayContains("allowedViewerUids", userId)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.toObjects(CheckIn::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .logIfActive(userId, OperationType.LIST, "checkins")

    private fun <T> Flow<T>.logIfActive(
        expectedUid: String,
        op: OperationType,
        path: String,
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(ex, op, path)
        }
        throw error
    }

    // --- Profile & Username Management ---

    suspend fun getUserProfile(targetUid: String): Result<UserProfile?> = try {
        requireUserId()
        require(targetUid.isNotBlank()) { "Target user ID cannot be blank" }
        val snap = db.collection("users").document(targetUid).get().await()
        Result.success(if (snap.exists()) snap.toObject(UserProfile::class.java, estimate) else null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "users/$targetUid")
        Result.failure(e)
    }

    suspend fun fetchUserProfiles(uids: Collection<String>): Map<String, UserProfile> {
        if (uids.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, UserProfile>()
        for (uid in uids.distinct()) {
            if (uid.isBlank()) continue
            getUserProfile(uid).getOrNull()?.let { result[uid] = it }
        }
        return result
    }

    suspend fun findUserByUsername(rawUsername: String): Result<UserProfile?> = try {
        requireUserId()
        val clean = rawUsername.trim().removePrefix("@").lowercase()
        if (!clean.matches(Regex("^[a-z0-9_]{3,30}$"))) {
            return Result.failure(IllegalArgumentException("Usernames are 3–30 lowercase letters, numbers, or underscores."))
        }
        val reservation = db.collection("usernames").document(clean).get().await()
        if (!reservation.exists()) return Result.success(null)
        val ownerUid = reservation.getString("uid").orEmpty()
        if (ownerUid.isBlank()) return Result.success(null)
        getUserProfile(ownerUid)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "usernames/$rawUsername")
        Result.failure(e)
    }

    suspend fun createInitialProfile(
        rawUsername: String,
        displayName: String,
        bio: String,
        avatarColorHex: String,
        avatarBase64: String? = null,
    ): Result<Unit> = try {
        val uid = requireUserId()
        val username = rawUsername.trim().removePrefix("@").lowercase()
        val cleanDisplay = displayName.trim().take(50)
        val cleanBio = bio.trim().take(160)
        require(username.matches(Regex("^[a-z0-9_]{3,30}$"))) {
            "Username must be 3–30 lowercase letters, numbers, or underscores."
        }
        require(cleanDisplay.isNotEmpty()) { "Display name is required." }

        val usernameRef = db.collection("usernames").document(username)
        val existingReservation = usernameRef.get().await()
        if (existingReservation.exists() && existingReservation.getString("uid") != uid) {
            return Result.failure(IllegalStateException("That @username is already taken."))
        }

        val batch = db.batch()
        if (!existingReservation.exists()) {
            batch.set(
                usernameRef,
                mapOf(
                    "uid" to uid,
                    "username" to username,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }
        val profileMap = mapOf<String, Any?>(
            "uid" to uid,
            "username" to username,
            "displayName" to cleanDisplay,
            "bio" to cleanBio,
            "avatarBase64" to avatarBase64?.takeIf { it.isNotBlank() && it.length <= 180_000 },
            "avatarColorHex" to avatarColorHex,
            "privateAccount" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).nonNullValues()
        batch.set(db.collection("users").document(uid), profileMap)

        val settingsRef = db.collection("users").document(uid).collection("private").document("settings")
        val settingsMap = mapOf<String, Any?>(
            "uid" to uid,
            "email" to auth.currentUser?.email?.take(160),
            "randomCheckInsEnabled" to true,
            "randomPerDay" to 3L,
            "fixedIntervalEnabled" to false,
            "intervalMinutes" to 180L,
            "activeStartMinutes" to 540L,
            "activeEndMinutes" to 1260L,
            "quietHoursEnabled" to true,
            "quietStartMinutes" to 1320L,
            "quietEndMinutes" to 480L,
            "activeDays" to listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L),
            "customTimesMinutes" to listOf(600L, 900L, 1140L),
            "notificationSound" to "gentle",
            "vibrationEnabled" to true,
            "defaultAudience" to AudienceType.MUTUALS.key,
            "selectedFriendUids" to emptyList<String>(),
            "darkModePreference" to "system",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).nonNullValues()
        batch.set(settingsRef, settingsMap)

        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun updateProfile(
        displayName: String,
        bio: String,
        privateAccount: Boolean,
        avatarColorHex: String,
        avatarBase64: String? = null,
    ): Result<Unit> = try {
        val uid = requireUserId()
        val cleanDisplay = displayName.trim().take(50)
        require(cleanDisplay.isNotEmpty()) { "Display name is required." }
        val payload = mutableMapOf<String, Any?>(
            "displayName" to cleanDisplay,
            "bio" to bio.trim().take(160),
            "privateAccount" to privateAccount,
            "avatarColorHex" to avatarColorHex,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (!avatarBase64.isNullOrBlank()) {
            payload["avatarBase64"] = avatarBase64.take(180_000)
        }
        db.collection("users").document(uid)
            .update(payload.nonNullValues())
            .await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }

    suspend fun saveSettings(settings: PrivateUserSettings): Result<Unit> = try {
        val uid = requireUserId()
        val ref = db.collection("users").document(uid).collection("private").document("settings")
        val snap = ref.get().await()
        val payload = mapOf<String, Any?>(
            "uid" to uid,
            "email" to (settings.email ?: auth.currentUser?.email)?.take(160),
            "randomCheckInsEnabled" to settings.randomCheckInsEnabled,
            "randomPerDay" to settings.randomPerDay.coerceIn(1L, 12L),
            "fixedIntervalEnabled" to settings.fixedIntervalEnabled,
            "intervalMinutes" to settings.intervalMinutes.coerceIn(30L, 720L),
            "activeStartMinutes" to settings.activeStartMinutes.coerceIn(0L, 1439L),
            "activeEndMinutes" to settings.activeEndMinutes.coerceIn(0L, 1439L),
            "quietHoursEnabled" to settings.quietHoursEnabled,
            "quietStartMinutes" to settings.quietStartMinutes.coerceIn(0L, 1439L),
            "quietEndMinutes" to settings.quietEndMinutes.coerceIn(0L, 1439L),
            "activeDays" to settings.activeDays.distinct().sorted().take(7),
            "customTimesMinutes" to settings.customTimesMinutes.distinct().sorted().take(12),
            "notificationSound" to settings.notificationSound,
            "vibrationEnabled" to settings.vibrationEnabled,
            "defaultAudience" to settings.defaultAudience,
            "selectedFriendUids" to settings.selectedFriendUids.distinct().take(100),
            "darkModePreference" to settings.darkModePreference,
            "updatedAt" to FieldValue.serverTimestamp(),
        ).nonNullValues()

        if (snap.exists()) {
            ref.update(payload).await()
        } else {
            val createMap = payload + ("createdAt" to FieldValue.serverTimestamp())
            ref.set(createMap).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}/private/settings")
        Result.failure(e)
    }

    // --- Check-ins & Media ---

    suspend fun uploadMediaItem(
        kind: String,
        mimeType: String,
        dataBase64: String,
        allowedViewerUids: List<String>,
        durationMs: Long? = null,
    ): Result<String> = try {
        val uid = requireUserId()
        require(dataBase64.isNotBlank() && dataBase64.length <= 450_000) {
            "Media exceeds size limit."
        }
        val viewers = (allowedViewerUids + uid).distinct().take(100)
        val docRef = db.collection("media_items").document()
        val payload = mapOf<String, Any?>(
            "ownerId" to uid,
            "kind" to kind,
            "mimeType" to mimeType,
            "dataBase64" to dataBase64,
            "durationMs" to durationMs?.coerceIn(0L, 60_000L),
            "allowedViewerUids" to viewers,
            "createdAt" to FieldValue.serverTimestamp(),
        ).nonNullValues()
        docRef.set(payload).await()
        mediaMemoryCache[docRef.id] = MediaItem(
            id = docRef.id,
            ownerId = uid,
            kind = kind,
            mimeType = mimeType,
            dataBase64 = dataBase64,
            durationMs = durationMs ?: 0L,
            allowedViewerUids = viewers,
        )
        Result.success(docRef.id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "media_items")
        Result.failure(e)
    }

    suspend fun getMediaItem(mediaId: String): Result<MediaItem?> {
        if (mediaId.isBlank()) return Result.success(null)
        mediaMemoryCache[mediaId]?.let { return Result.success(it) }
        return try {
            requireUserId()
            val snap = db.collection("media_items").document(mediaId).get().await()
            val item = if (snap.exists()) snap.toObject(MediaItem::class.java, estimate) else null
            if (item != null) mediaMemoryCache[mediaId] = item
            Result.success(item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "media_items/$mediaId")
            Result.failure(e)
        }
    }

    suspend fun submitCheckIn(
        promptId: String,
        status: CheckInStatus,
        emoji: String?,
        text: String?,
        photoBase64: String?,
        audienceType: AudienceType,
        allowedViewerUids: List<String>,
        promptedAtMs: Long? = null,
        deadlineAtMs: Long? = null,
    ): Result<Unit> = try {
        val uid = requireUserId()
        val safePromptId = promptId.ifBlank { "manual_${UUID.randomUUID().toString().take(8)}" }
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(80)
        val viewers = (allowedViewerUids + uid).distinct().take(100)

        val mediaId = if (!photoBase64.isNullOrBlank() && status == CheckInStatus.RESPONDED) {
            uploadMediaItem(
                kind = "photo",
                mimeType = "image/jpeg",
                dataBase64 = photoBase64,
                allowedViewerUids = viewers,
            ).getOrThrow()
        } else null

        val docId = "${uid}_${safePromptId}".take(128)
        val docRef = db.collection("checkins").document(docId)
        val cleanText = text?.trim()?.take(280)?.takeIf { it.isNotEmpty() }
        val cleanEmoji = emoji?.trim()?.take(16)?.takeIf { it.isNotEmpty() }

        val existingSnap = docRef.get().await()
        val payload = mapOf<String, Any?>(
            "authorId" to uid,
            "promptId" to safePromptId,
            "status" to status.key,
            "emoji" to cleanEmoji,
            "text" to cleanText,
            "mediaId" to mediaId,
            "audienceType" to audienceType.key,
            "allowedViewerUids" to viewers,
            "updatedAt" to FieldValue.serverTimestamp(),
        ).nonNullValues()

        if (existingSnap.exists()) {
            docRef.update(
                payload.filterKeys { it != "authorId" && it != "promptId" }
            ).await()
        } else {
            val createPayload = payload.toMutableMap().apply {
                put("createdAt", FieldValue.serverTimestamp())
                if (promptedAtMs != null && promptedAtMs > 0L) {
                    put("promptedAt", Timestamp(Date(promptedAtMs)))
                }
                if (deadlineAtMs != null && deadlineAtMs > 0L) {
                    put("deadlineAt", Timestamp(Date(deadlineAtMs)))
                }
            }
            docRef.set(createPayload).await()
        }

        val summary = when (status) {
            CheckInStatus.RESPONDED -> listOfNotNull(cleanEmoji, cleanText).joinToString(" ").ifBlank {
                if (mediaId != null) "Shared a photo" else "Checked in"
            }.take(80)
            CheckInStatus.SKIPPED -> "Skipped"
            CheckInStatus.NOT_RESPONDED -> "Not responded"
        }
        db.collection("users").document(uid).update(
            mapOf(
                "lastCheckInAt" to FieldValue.serverTimestamp(),
                "lastCheckInSummary" to summary,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()

        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "checkins")
        Result.failure(e)
    }

    suspend fun deleteCheckIn(checkinId: String): Result<Unit> = try {
        requireUserId()
        db.collection("checkins").document(checkinId).delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "checkins/$checkinId")
        Result.failure(e)
    }

    // --- Mutual Following, Friend Requests, Friendships, Block & Report ---

    suspend fun followUser(targetUid: String): Result<Unit> = try {
        val uid = requireUserId()
        require(targetUid != uid) { "You cannot follow yourself." }
        val docId = "${uid}_${targetUid}"
        db.collection("follows").document(docId).set(
            mapOf(
                "followerId" to uid,
                "followedId" to targetUid,
                "participants" to listOf(uid, targetUid),
                "createdAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "follows/${auth.currentUser?.uid}_$targetUid")
        Result.failure(e)
    }

    suspend fun unfollowUser(targetUid: String): Result<Unit> = try {
        val uid = requireUserId()
        db.collection("follows").document("${uid}_${targetUid}").delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "follows/${auth.currentUser?.uid}_$targetUid")
        Result.failure(e)
    }

    suspend fun sendFriendRequest(targetUid: String): Result<Unit> = try {
        val uid = requireUserId()
        require(targetUid != uid) { "You cannot add yourself." }
        val docId = "${uid}_${targetUid}"
        val ref = db.collection("friend_requests").document(docId)
        val snap = ref.get().await()
        if (snap.exists() && snap.getString("status") == FriendRequestStatus.PENDING.key) {
            return Result.failure(IllegalStateException("Friend request already sent."))
        }
        // Reset declined/cancelled previous request if needed by deleting first
        if (snap.exists()) ref.delete().await()
        ref.set(
            mapOf(
                "fromUid" to uid,
                "toUid" to targetUid,
                "participants" to listOf(uid, targetUid),
                "status" to FriendRequestStatus.PENDING.key,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "friend_requests/${auth.currentUser?.uid}_$targetUid")
        Result.failure(e)
    }

    suspend fun respondToFriendRequest(request: FriendRequest, accept: Boolean): Result<Unit> = try {
        val uid = requireUserId()
        val reqRef = db.collection("friend_requests").document(request.id)
        val batch = db.batch()
        batch.update(
            reqRef,
            mapOf(
                "status" to if (accept) FriendRequestStatus.ACCEPTED.key else FriendRequestStatus.DECLINED.key,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        if (accept) {
            val pair = listOf(request.fromUid, request.toUid).sorted()
            val friendshipRef = db.collection("friendships").document("${pair[0]}_${pair[1]}")
            batch.set(
                friendshipRef,
                mapOf(
                    "memberUids" to pair,
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "friend_requests/${request.id}")
        Result.failure(e)
    }

    suspend fun cancelFriendRequest(request: FriendRequest): Result<Unit> = try {
        requireUserId()
        db.collection("friend_requests").document(request.id).update(
            mapOf(
                "status" to FriendRequestStatus.CANCELLED.key,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "friend_requests/${request.id}")
        Result.failure(e)
    }

    suspend fun removeFriend(targetUid: String): Result<Unit> = try {
        val uid = requireUserId()
        val pair = listOf(uid, targetUid).sorted()
        db.collection("friendships").document("${pair[0]}_${pair[1]}").delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "friendships")
        Result.failure(e)
    }

    suspend fun blockUser(targetUid: String): Result<Unit> = try {
        val uid = requireUserId()
        require(targetUid != uid) { "Cannot block yourself." }
        val batch = db.batch()
        batch.set(
            db.collection("blocks").document("${uid}_${targetUid}"),
            mapOf(
                "blockerId" to uid,
                "blockedId" to targetUid,
                "participants" to listOf(uid, targetUid),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        // Best-effort cleanup of follow edges & friendship
        batch.delete(db.collection("follows").document("${uid}_${targetUid}"))
        batch.delete(db.collection("follows").document("${targetUid}_${uid}"))
        val pair = listOf(uid, targetUid).sorted()
        batch.delete(db.collection("friendships").document("${pair[0]}_${pair[1]}"))
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "blocks/${auth.currentUser?.uid}_$targetUid")
        Result.failure(e)
    }

    suspend fun unblockUser(targetUid: String): Result<Unit> = try {
        val uid = requireUserId()
        db.collection("blocks").document("${uid}_${targetUid}").delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "blocks/${auth.currentUser?.uid}_$targetUid")
        Result.failure(e)
    }

    suspend fun reportUser(
        reportedUid: String,
        reason: String,
        details: String = "",
        checkinId: String? = null,
    ): Result<Unit> = try {
        val uid = requireUserId()
        require(reportedUid != uid) { "Cannot report yourself." }
        val payload = mapOf<String, Any?>(
            "reporterId" to uid,
            "reportedUid" to reportedUid,
            "reason" to reason.trim().take(80),
            "details" to details.trim().take(500).takeIf { it.isNotEmpty() },
            "checkinId" to checkinId?.takeIf { it.isNotBlank() },
            "status" to "submitted",
            "createdAt" to FieldValue.serverTimestamp(),
        ).nonNullValues()
        db.collection("reports").document().set(payload).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "reports")
        Result.failure(e)
    }

    suspend fun deleteAccountData(username: String?): Result<Unit> = try {
        val uid = requireUserId()
        val batch = db.batch()
        if (!username.isNullOrBlank()) {
            batch.delete(db.collection("usernames").document(username.lowercase()))
        }
        batch.delete(db.collection("users").document(uid).collection("private").document("settings"))
        batch.delete(db.collection("users").document(uid))
        batch.commit().await()
        auth.currentUser?.delete()?.await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}")
        Result.failure(e)
    }
}
