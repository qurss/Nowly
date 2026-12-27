package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.nonNullValues
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.MessageKind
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class MessagingRepository(
    private val db: FirebaseFirestore,
    private val nowlyRepository: NowlyRepository,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context, nowlyRepository: NowlyRepository) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        nowlyRepository = nowlyRepository,
    )

    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before messaging.")

    fun observeConversations(userId: String): Flow<List<Conversation>> =
        db.collection("conversations")
            .whereArrayContains("memberUids", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(Conversation::class.java, estimate)
                    .sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val ex = firestoreError ?: (error as? Exception)
                if (ex != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(ex, OperationType.LIST, "conversations")
                }
                throw error
            }

    fun observeMessages(conversationId: String, userId: String): Flow<List<ChatMessage>> =
        db.collection("conversations").document(conversationId)
            .collection("messages")
            .whereArrayContains("memberUids", userId)
            .limit(200)
            .snapshots()
            .map { snap ->
                snap.toObjects(ChatMessage::class.java, estimate)
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val ex = firestoreError ?: (error as? Exception)
                if (ex != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(ex, OperationType.LIST, "conversations/$conversationId/messages")
                }
                throw error
            }

    suspend fun getOrCreateDirectConversation(peerUid: String): Result<String> = try {
        val uid = requireUserId()
        require(peerUid != uid) { "Cannot message yourself." }
        val pair = listOf(uid, peerUid).sorted()
        val cid = "dm_${pair[0]}_${pair[1]}"
        val ref = db.collection("conversations").document(cid)
        val snap = ref.get().await()
        if (!snap.exists()) {
            ref.set(
                mapOf(
                    "kind" to "direct",
                    "memberUids" to pair,
                    "adminUids" to pair,
                    "createdBy" to uid,
                    "readByUids" to listOf(uid),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
        Result.success(cid)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "conversations")
        Result.failure(e)
    }

    suspend fun createGroupConversation(title: String, memberUids: List<String>): Result<String> = try {
        val uid = requireUserId()
        val cleanTitle = title.trim().take(60)
        require(cleanTitle.isNotEmpty()) { "Group name is required." }
        val members = (memberUids + uid).distinct().take(50)
        require(members.size >= 2) { "Select at least one person to start a group." }
        val cid = "grp_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        db.collection("conversations").document(cid).set(
            mapOf(
                "kind" to "group",
                "title" to cleanTitle,
                "memberUids" to members,
                "adminUids" to listOf(uid),
                "createdBy" to uid,
                "readByUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        Result.success(cid)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "conversations")
        Result.failure(e)
    }

    suspend fun sendMessage(
        conversation: Conversation,
        kind: MessageKind,
        text: String? = null,
        mediaBase64: String? = null,
        voiceDurationMs: Long = 0L,
    ): Result<Unit> = try {
        val uid = requireUserId()
        val members = (conversation.memberUids + uid).distinct().take(50)
        val cleanText = text?.trim()?.take(1000)?.takeIf { it.isNotEmpty() }
        val mediaId = when (kind) {
            MessageKind.PHOTO -> {
                require(!mediaBase64.isNullOrBlank()) { "Photo missing." }
                nowlyRepository.uploadMediaItem(
                    kind = "photo",
                    mimeType = "image/jpeg",
                    dataBase64 = mediaBase64,
                    allowedViewerUids = members,
                ).getOrThrow()
            }
            MessageKind.VOICE -> {
                require(!mediaBase64.isNullOrBlank()) { "Voice message missing." }
                nowlyRepository.uploadMediaItem(
                    kind = "voice",
                    mimeType = "audio/mp4",
                    dataBase64 = mediaBase64,
                    allowedViewerUids = members,
                    durationMs = voiceDurationMs,
                ).getOrThrow()
            }
            MessageKind.TEXT -> {
                require(!cleanText.isNullOrBlank()) { "Message cannot be empty." }
                null
            }
        }

        val convRef = db.collection("conversations").document(conversation.id)
        val msgRef = convRef.collection("messages").document()
        val msgPayload = mapOf<String, Any?>(
            "conversationId" to conversation.id,
            "senderId" to uid,
            "memberUids" to members,
            "kind" to kind.key,
            "text" to cleanText,
            "mediaId" to mediaId,
            "voiceDurationMs" to if (kind == MessageKind.VOICE) voiceDurationMs.coerceIn(0L, 60_000L) else null,
            "readByUids" to listOf(uid),
            "createdAt" to FieldValue.serverTimestamp(),
        ).nonNullValues()

        val preview = when (kind) {
            MessageKind.TEXT -> cleanText.orEmpty().take(160)
            MessageKind.PHOTO -> "Sent a photo"
            MessageKind.VOICE -> "Voice message"
        }

        val batch = db.batch()
        batch.set(msgRef, msgPayload)
        batch.update(
            convRef,
            mapOf(
                "lastMessageText" to preview,
                "lastMessageKind" to kind.key,
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "readByUids" to listOf(uid),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "conversations/${conversation.id}/messages")
        Result.failure(e)
    }

    suspend fun markConversationRead(conversation: Conversation, messages: List<ChatMessage>): Result<Unit> = try {
        val uid = requireUserId()
        val batch = db.batch()
        var hasChanges = false
        if (uid !in conversation.readByUids) {
            batch.update(
                db.collection("conversations").document(conversation.id),
                mapOf(
                    "readByUids" to FieldValue.arrayUnion(uid),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            hasChanges = true
        }
        messages.filter { it.senderId != uid && uid !in it.readByUids }.takeLast(20).forEach { msg ->
            batch.update(
                db.collection("conversations").document(conversation.id)
                    .collection("messages").document(msg.id),
                mapOf("readByUids" to FieldValue.arrayUnion(uid)),
            )
            hasChanges = true
        }
        if (hasChanges) batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
        Result.failure(e)
    }

    suspend fun updateGroupMembers(
        conversation: Conversation,
        title: String,
        newMemberUids: List<String>,
    ): Result<Unit> = try {
        val uid = requireUserId()
        val cleanTitle = title.trim().take(60).ifBlank { conversation.title ?: "Group chat" }
        val members = (newMemberUids + uid).distinct().take(50)
        val admins = conversation.adminUids.filter { it in members }.ifEmpty { listOf(uid) }
        db.collection("conversations").document(conversation.id).update(
            mapOf(
                "title" to cleanTitle,
                "memberUids" to members,
                "adminUids" to admins,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
        Result.failure(e)
    }

    suspend fun leaveGroup(conversation: Conversation): Result<Unit> = try {
        val uid = requireUserId()
        val remaining = conversation.memberUids.filter { it != uid }
        if (remaining.isEmpty()) {
            db.collection("conversations").document(conversation.id).delete().await()
        } else {
            val remainingAdmins = conversation.adminUids.filter { it != uid }.ifEmpty { listOf(remaining.first()) }
            db.collection("conversations").document(conversation.id).update(
                mapOf(
                    "memberUids" to remaining,
                    "adminUids" to remainingAdmins,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
        Result.failure(e)
    }
}
