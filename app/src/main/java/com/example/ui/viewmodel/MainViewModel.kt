package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.UiState
import com.example.core.entitlements.EntitlementsProvider
import com.example.core.entitlements.FreeTierEntitlementsProvider
import com.example.core.friendlyErrorMessage
import com.example.data.local.SchedulePreferencesStore
import com.example.data.model.AudienceType
import com.example.data.model.BlockRecord
import com.example.data.model.ChatMessage
import com.example.data.model.CheckIn
import com.example.data.model.CheckInStatus
import com.example.data.model.Conversation
import com.example.data.model.FollowEdge
import com.example.data.model.FriendRequest
import com.example.data.model.FriendRequestStatus
import com.example.data.model.Friendship
import com.example.data.model.MediaItem
import com.example.data.model.MessageKind
import com.example.data.model.PendingPrompt
import com.example.data.model.PrivateUserSettings
import com.example.data.model.UserProfile
import com.example.data.repository.MessagingRepository
import com.example.data.repository.NowlyRepository
import com.example.notifications.CheckInScheduler
import com.example.notifications.NotificationHelper
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SocialGraphState(
    val followingUids: Set<String> = emptySet(),
    val followerUids: Set<String> = emptySet(),
    val mutualUids: Set<String> = emptySet(),
    val friendUids: Set<String> = emptySet(),
    val incomingRequests: List<FriendRequest> = emptyList(),
    val outgoingRequests: List<FriendRequest> = emptyList(),
    val blockedByMeUids: Set<String> = emptySet(),
    val blockingMeUids: Set<String> = emptySet(),
) {
    val allHiddenUids: Set<String> get() = blockedByMeUids + blockingMeUids
}

sealed interface UserEvent {
    data class Toast(val message: String, val isError: Boolean = false) : UserEvent
    data class OpenChat(val conversationId: String) : UserEvent
    data object CheckInSubmitted : UserEvent
    data object AccountDeleted : UserEvent
}

class MainViewModel(
    val currentUserId: String,
    private val repository: NowlyRepository,
    private val messagingRepository: MessagingRepository,
    private val prefsStore: SchedulePreferencesStore,
    private val appContext: Context,
    val entitlements: EntitlementsProvider = FreeTierEntitlementsProvider(),
) : ViewModel() {

    private val _events = MutableSharedFlow<UserEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UserEvent> = _events.asSharedFlow()

    private val _profiles = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
    val profiles: StateFlow<Map<String, UserProfile>> = _profiles.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _searchResult = MutableStateFlow<UiState<UserProfile?>>(UiState.Success(null))
    val searchResult: StateFlow<UiState<UserProfile?>> = _searchResult.asStateFlow()

    val pendingPrompt: StateFlow<PendingPrompt?> = prefsStore.pendingPromptFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val nextScheduledAtMs: StateFlow<Long> = prefsStore.nextScheduledAtFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0L)

    val myProfile: StateFlow<UiState<UserProfile?>> = repository.observeMyProfile(currentUserId)
        .onEach { profile ->
            if (profile != null) {
                _profiles.value = _profiles.value + (profile.uid to profile)
            }
        }
        .toUiStateFlow("Failed to load profile")

    val mySettings: StateFlow<PrivateUserSettings> = repository.observeMySettings(currentUserId)
        .onEach { settings ->
            if (settings != null) {
                prefsStore.saveFromSettings(settings)
            }
        }
        .map { it ?: PrivateUserSettings(uid = currentUserId) }
        .catch { error ->
            rethrowIfPureCancellation(error)
            Log.w(TAG, "Settings listener issue", rootCause(error))
            emit(PrivateUserSettings(uid = currentUserId))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PrivateUserSettings(uid = currentUserId))

    val socialGraph: StateFlow<SocialGraphState> = combine(
        repository.observeFollows(currentUserId).catch { rethrowIfPureCancellation(it); emit(emptyList()) },
        repository.observeFriendRequests(currentUserId).catch { rethrowIfPureCancellation(it); emit(emptyList()) },
        repository.observeFriendships(currentUserId).catch { rethrowIfPureCancellation(it); emit(emptyList()) },
        repository.observeBlocks(currentUserId).catch { rethrowIfPureCancellation(it); emit(emptyList()) },
    ) { follows, requests, friendships, blocks ->
        buildSocialGraph(follows, requests, friendships, blocks)
    }
        .onEach { graph ->
            val uids = (graph.followingUids + graph.followerUids + graph.friendUids +
                graph.blockedByMeUids +
                graph.incomingRequests.map { it.fromUid } +
                graph.outgoingRequests.map { it.toUid })
            ensureProfilesLoaded(uids)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SocialGraphState())

    val checkIns: StateFlow<UiState<List<CheckIn>>> = repository.observeVisibleCheckIns(currentUserId)
        .onEach { list -> ensureProfilesLoaded(list.map { it.authorId }) }
        .toUiStateFlow("Failed to load check-ins")

    private val seenConversationTimestamps = mutableMapOf<String, Long>()
    private var initialConversationsLoaded = false

    val conversations: StateFlow<UiState<List<Conversation>>> = messagingRepository.observeConversations(currentUserId)
        .onEach { list ->
            val allMemberUids = list.flatMap { it.memberUids }
            ensureProfilesLoaded(allMemberUids)
            if (initialConversationsLoaded) {
                list.forEach { conv ->
                    val ts = conv.lastMessageAt?.toDate()?.time ?: 0L
                    val prev = seenConversationTimestamps[conv.id] ?: 0L
                    if (ts > prev && conv.lastMessageSenderId != null && conv.lastMessageSenderId != currentUserId &&
                        currentUserId !in conv.readByUids
                    ) {
                        val senderName = if (conv.kind == "group") {
                            conv.title ?: "Group chat"
                        } else {
                            _profiles.value[conv.lastMessageSenderId]?.displayName ?: "New message"
                        }
                        NotificationHelper.showMessageNotification(
                            context = appContext,
                            conversationId = conv.id,
                            senderName = senderName,
                            preview = conv.lastMessageText ?: "Sent a message",
                        )
                    }
                    seenConversationTimestamps[conv.id] = maxOf(prev, ts)
                }
            } else {
                list.forEach { conv ->
                    seenConversationTimestamps[conv.id] = conv.lastMessageAt?.toDate()?.time ?: 0L
                }
                initialConversationsLoaded = true
            }
        }
        .toUiStateFlow("Failed to load conversations")

    init {
        viewModelScope.launch {
            CheckInScheduler.rescheduleNext(appContext)
        }
    }

    private fun buildSocialGraph(
        follows: List<FollowEdge>,
        requests: List<FriendRequest>,
        friendships: List<Friendship>,
        blocks: List<BlockRecord>,
    ): SocialGraphState {
        val following = follows.filter { it.followerId == currentUserId }.map { it.followedId }.toSet()
        val followers = follows.filter { it.followedId == currentUserId }.map { it.followerId }.toSet()
        val mutuals = following.intersect(followers)
        val friends = friendships.flatMap { it.memberUids }.filter { it != currentUserId }.toSet()
        val pending = requests.filter { it.status == FriendRequestStatus.PENDING.key }
        val incoming = pending.filter { it.toUid == currentUserId }
        val outgoing = pending.filter { it.fromUid == currentUserId }
        val blockedByMe = blocks.filter { it.blockerId == currentUserId }.map { it.blockedId }.toSet()
        val blockingMe = blocks.filter { it.blockedId == currentUserId }.map { it.blockerId }.toSet()
        return SocialGraphState(
            followingUids = following,
            followerUids = followers,
            mutualUids = mutuals,
            friendUids = friends,
            incomingRequests = incoming,
            outgoingRequests = outgoing,
            blockedByMeUids = blockedByMe,
            blockingMeUids = blockingMe,
        )
    }

    fun ensureProfilesLoaded(uids: Collection<String>) {
        val missing = uids.filter { it.isNotBlank() && it !in _profiles.value }.distinct()
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val loaded = repository.fetchUserProfiles(missing)
            if (loaded.isNotEmpty()) {
                _profiles.value = _profiles.value + loaded
            }
        }
    }

    fun observeMessages(conversationId: String) =
        messagingRepository.observeMessages(conversationId, currentUserId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = rootCause(error)
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error(friendlyErrorMessage(fsErr ?: error, "Unable to load messages.")))
            }

    suspend fun loadMediaItem(mediaId: String): MediaItem? =
        repository.getMediaItem(mediaId).getOrNull()

    // --- Profile & Settings Actions ---

    fun createProfile(
        username: String,
        displayName: String,
        bio: String,
        avatarColorHex: String,
        avatarBase64: String?,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.createInitialProfile(username, displayName, bio, avatarColorHex, avatarBase64)
            _isBusy.value = false
            res.onSuccess {
                CheckInScheduler.rescheduleNext(appContext)
                _events.emit(UserEvent.Toast("Welcome to Nowly!"))
            }.onFailure {
                _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Could not create profile."), isError = true))
            }
        }
    }

    fun updateProfile(
        displayName: String,
        bio: String,
        privateAccount: Boolean,
        avatarColorHex: String,
        avatarBase64: String?,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateProfile(displayName, bio, privateAccount, avatarColorHex, avatarBase64)
            _isBusy.value = false
            res.onSuccess {
                _events.emit(UserEvent.Toast("Profile updated"))
            }.onFailure {
                _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Could not update profile."), isError = true))
            }
        }
    }

    fun saveSettings(updated: PrivateUserSettings) {
        viewModelScope.launch {
            prefsStore.saveFromSettings(updated)
            val res = repository.saveSettings(updated)
            CheckInScheduler.rescheduleNext(appContext)
            res.onSuccess {
                _events.emit(UserEvent.Toast("Preferences saved"))
            }.onFailure {
                _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Saved locally; sync failed."), isError = true))
            }
        }
    }

    fun setDarkMode(mode: String) {
        viewModelScope.launch {
            prefsStore.setDarkMode(mode)
            val updated = mySettings.value.copy(darkModePreference = mode)
            repository.saveSettings(updated)
        }
    }

    fun triggerTestPrompt() {
        viewModelScope.launch {
            CheckInScheduler.triggerImmediatePromptForUser(appContext)
            _events.emit(UserEvent.Toast("Check-in prompt triggered"))
        }
    }

    // --- Check-in Actions ---

    fun resolveAudienceUids(audienceType: AudienceType, customSelectedUids: Set<String>): List<String> {
        val graph = socialGraph.value
        val hidden = graph.allHiddenUids
        val base = when (audienceType) {
            AudienceType.MUTUALS -> graph.mutualUids
            AudienceType.FRIENDS -> graph.friendUids
            AudienceType.SELECTED -> customSelectedUids
            AudienceType.PRIVATE -> emptySet()
        }
        return ((base - hidden) + currentUserId).distinct().take(100)
    }

    fun submitCheckIn(
        promptId: String,
        emoji: String?,
        text: String?,
        photoBase64: String?,
        audienceType: AudienceType,
        selectedUids: Set<String>,
        promptedAtMs: Long? = null,
        deadlineAtMs: Long? = null,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val viewers = resolveAudienceUids(audienceType, selectedUids)
            val res = repository.submitCheckIn(
                promptId = promptId,
                status = CheckInStatus.RESPONDED,
                emoji = emoji,
                text = text,
                photoBase64 = photoBase64,
                audienceType = audienceType,
                allowedViewerUids = viewers,
                promptedAtMs = promptedAtMs,
                deadlineAtMs = deadlineAtMs,
            )
            _isBusy.value = false
            res.onSuccess {
                prefsStore.markPromptHandled(promptId)
                NotificationHelper.cancelCheckInPrompt(appContext)
                _events.emit(UserEvent.CheckInSubmitted)
                _events.emit(UserEvent.Toast("Check-in shared"))
            }.onFailure {
                _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Could not share check-in."), isError = true))
            }
        }
    }

    fun skipCheckIn(promptId: String, promptedAtMs: Long? = null, deadlineAtMs: Long? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            val viewers = resolveAudienceUids(AudienceType.fromKey(mySettings.value.defaultAudience), mySettings.value.selectedFriendUids.toSet())
            val res = repository.submitCheckIn(
                promptId = promptId,
                status = CheckInStatus.SKIPPED,
                emoji = null,
                text = null,
                photoBase64 = null,
                audienceType = AudienceType.fromKey(mySettings.value.defaultAudience),
                allowedViewerUids = viewers,
                promptedAtMs = promptedAtMs,
                deadlineAtMs = deadlineAtMs,
            )
            _isBusy.value = false
            res.onSuccess {
                prefsStore.markPromptHandled(promptId)
                NotificationHelper.cancelCheckInPrompt(appContext)
                _events.emit(UserEvent.CheckInSubmitted)
                _events.emit(UserEvent.Toast("Check-in skipped"))
            }.onFailure {
                _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Could not skip check-in."), isError = true))
            }
        }
    }

    fun markPromptMissed(prompt: PendingPrompt) {
        viewModelScope.launch {
            if (prefsStore.isPromptHandled(prompt.promptId)) return@launch
            val viewers = resolveAudienceUids(AudienceType.MUTUALS, emptySet())
            repository.submitCheckIn(
                promptId = prompt.promptId,
                status = CheckInStatus.NOT_RESPONDED,
                emoji = null,
                text = null,
                photoBase64 = null,
                audienceType = AudienceType.MUTUALS,
                allowedViewerUids = viewers,
                promptedAtMs = prompt.promptedAtMs,
                deadlineAtMs = prompt.deadlineAtMs,
            ).onSuccess {
                prefsStore.markPromptHandled(prompt.promptId)
            }
        }
    }

    fun deleteCheckIn(checkinId: String) {
        viewModelScope.launch {
            repository.deleteCheckIn(checkinId)
                .onSuccess { _events.emit(UserEvent.Toast("Check-in deleted")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    // --- Social Circle Actions ---

    fun searchByUsername(raw: String) {
        val clean = raw.trim().removePrefix("@").lowercase()
        if (clean.isBlank()) {
            _searchResult.value = UiState.Success(null)
            return
        }
        viewModelScope.launch {
            _searchResult.value = UiState.Loading
            repository.findUserByUsername(clean)
                .onSuccess { profile ->
                    if (profile != null) {
                        _profiles.value = _profiles.value + (profile.uid to profile)
                    }
                    _searchResult.value = UiState.Success(profile)
                }
                .onFailure {
                    _searchResult.value = UiState.Error(friendlyErrorMessage(it, "Search failed."))
                }
        }
    }

    fun clearSearch() {
        _searchResult.value = UiState.Success(null)
    }

    fun followUser(targetUid: String) {
        viewModelScope.launch {
            repository.followUser(targetUid)
                .onSuccess { _events.emit(UserEvent.Toast("Following")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Could not follow user."), isError = true)) }
        }
    }

    fun unfollowUser(targetUid: String) {
        viewModelScope.launch {
            repository.unfollowUser(targetUid)
                .onSuccess { _events.emit(UserEvent.Toast("Unfollowed")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun sendFriendRequest(targetUid: String) {
        viewModelScope.launch {
            repository.sendFriendRequest(targetUid)
                .onSuccess { _events.emit(UserEvent.Toast("Friend request sent")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun respondToFriendRequest(request: FriendRequest, accept: Boolean) {
        viewModelScope.launch {
            repository.respondToFriendRequest(request, accept)
                .onSuccess { _events.emit(UserEvent.Toast(if (accept) "Friend added!" else "Request declined")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun cancelFriendRequest(request: FriendRequest) {
        viewModelScope.launch {
            repository.cancelFriendRequest(request)
                .onSuccess { _events.emit(UserEvent.Toast("Request cancelled")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun removeFriend(targetUid: String) {
        viewModelScope.launch {
            repository.removeFriend(targetUid)
                .onSuccess { _events.emit(UserEvent.Toast("Friend removed")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun blockUser(targetUid: String) {
        viewModelScope.launch {
            repository.blockUser(targetUid)
                .onSuccess { _events.emit(UserEvent.Toast("User blocked")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun unblockUser(targetUid: String) {
        viewModelScope.launch {
            repository.unblockUser(targetUid)
                .onSuccess { _events.emit(UserEvent.Toast("User unblocked")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun reportUser(reportedUid: String, reason: String, details: String, checkinId: String? = null) {
        viewModelScope.launch {
            repository.reportUser(reportedUid, reason, details, checkinId)
                .onSuccess { _events.emit(UserEvent.Toast("Report submitted. Thank you.")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    // --- Messaging Actions ---

    fun startDirectChat(peerUid: String) {
        viewModelScope.launch {
            messagingRepository.getOrCreateDirectConversation(peerUid)
                .onSuccess { cid -> _events.emit(UserEvent.OpenChat(cid)) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun createGroupChat(title: String, memberUids: List<String>) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = messagingRepository.createGroupConversation(title, memberUids)
            _isBusy.value = false
            res.onSuccess { cid -> _events.emit(UserEvent.OpenChat(cid)) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun sendMessage(
        conversation: Conversation,
        kind: MessageKind,
        text: String? = null,
        mediaBase64: String? = null,
        voiceDurationMs: Long = 0L,
    ) {
        viewModelScope.launch {
            messagingRepository.sendMessage(conversation, kind, text, mediaBase64, voiceDurationMs)
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Message failed."), isError = true)) }
        }
    }

    fun markConversationRead(conversation: Conversation, messages: List<ChatMessage>) {
        viewModelScope.launch {
            messagingRepository.markConversationRead(conversation, messages)
        }
    }

    fun updateGroupMembers(conversation: Conversation, title: String, newMembers: List<String>) {
        viewModelScope.launch {
            messagingRepository.updateGroupMembers(conversation, title, newMembers)
                .onSuccess { _events.emit(UserEvent.Toast("Group updated")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun leaveGroup(conversation: Conversation) {
        viewModelScope.launch {
            messagingRepository.leaveGroup(conversation)
                .onSuccess { _events.emit(UserEvent.Toast("Left group")) }
                .onFailure { _events.emit(UserEvent.Toast(friendlyErrorMessage(it), isError = true)) }
        }
    }

    fun deleteAccount(username: String?) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteAccountData(username)
            _isBusy.value = false
            res.onSuccess {
                prefsStore.clearAll()
                _events.emit(UserEvent.AccountDeleted)
            }.onFailure {
                _events.emit(UserEvent.Toast(friendlyErrorMessage(it, "Re-sign in recently to delete your account."), isError = true))
            }
        }
    }

    private fun <T> kotlinx.coroutines.flow.Flow<T>.toUiStateFlow(fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = rootCause(error)
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error(friendlyErrorMessage(fsErr ?: error, fallbackError)))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private fun rootCause(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun rethrowIfPureCancellation(error: Throwable) {
        if (rootCause(error) == null && error is CancellationException) throw error
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
