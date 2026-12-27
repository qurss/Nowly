package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.MediaUtils
import com.example.core.TimeFormatters
import com.example.core.UiState
import com.example.core.VoiceNotePlayer
import com.example.core.VoiceNoteRecorder
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.MediaItem
import com.example.data.model.MessageKind
import com.example.data.model.UserProfile
import com.example.ui.components.RemoteMediaPhoto
import com.example.ui.components.UserAvatar
import com.example.ui.components.VoiceNoteBubbleContent
import com.example.ui.viewmodel.SocialGraphState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Composable
fun ChatThreadScreen(
    currentUserId: String,
    conversation: Conversation,
    messagesFlow: Flow<UiState<List<ChatMessage>>>,
    profiles: Map<String, UserProfile>,
    socialGraph: SocialGraphState,
    loadMedia: suspend (String) -> MediaItem?,
    onSendMessage: (kind: MessageKind, text: String?, mediaBase64: String?, voiceDurationMs: Long) -> Unit,
    onMarkRead: (List<ChatMessage>) -> Unit,
    onUpdateGroup: (title: String, memberUids: List<String>) -> Unit,
    onLeaveGroup: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messagesState by messagesFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val listState = rememberLazyListState()

    val voiceRecorder = remember(context) { VoiceNoteRecorder(context.applicationContext) }
    val voicePlayer = remember(context) { VoiceNotePlayer(context.applicationContext) }
    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.stopAndDiscard()
            voicePlayer.stop()
        }
    }

    var textInput by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    var recordingStartMs by remember { mutableLongStateOf(0L) }
    var recordingElapsedMs by remember { mutableLongStateOf(0L) }
    var micError by remember { mutableStateOf<String?>(null) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var showManageGroup by remember { mutableStateOf(false) }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            recordingElapsedMs = System.currentTimeMillis() - recordingStartMs
            if (recordingElapsedMs >= 29_000L) {
                isRecording = false
                voiceRecorder.stopAndEncode().onSuccess { (b64, dur) ->
                    onSendMessage(MessageKind.VOICE, null, b64, dur)
                }
                break
            }
            delay(200L)
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            voiceRecorder.startRecording()
                .onSuccess {
                    recordingStartMs = System.currentTimeMillis()
                    recordingElapsedMs = 0L
                    isRecording = true
                    micError = null
                }
                .onFailure { micError = "Could not start microphone recording." }
        } else {
            micError = "Microphone permission is required for voice notes."
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                MediaUtils.compressUriToBase64(context, uri)
                    .onSuccess { b64 -> onSendMessage(MessageKind.PHOTO, null, b64, 0L) }
                    .onFailure { micError = it.message ?: "Could not send photo." }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        val uri = cameraUri
        if (ok && uri != null) {
            scope.launch {
                MediaUtils.compressUriToBase64(context, uri)
                    .onSuccess { b64 -> onSendMessage(MessageKind.PHOTO, null, b64, 0L) }
                    .onFailure { micError = it.message ?: "Could not send photo." }
            }
        }
    }

    val isGroup = conversation.kind == "group"
    val isAdmin = currentUserId in conversation.adminUids
    val peerUid = conversation.memberUids.firstOrNull { it != currentUserId }
    val peerProfile = peerUid?.let { profiles[it] }
    val headerTitle = if (isGroup) conversation.title ?: "Group chat"
    else peerProfile?.displayName ?: "Direct chat"

    LaunchedEffect(messagesState) {
        val list = (messagesState as? UiState.Success)?.data.orEmpty()
        if (list.isNotEmpty()) {
            onMarkRead(list)
            listState.animateScrollToItem(list.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Top bar
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                if (isGroup) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Group, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                } else {
                    UserAvatar(profile = peerProfile, size = 40.dp)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(headerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (isGroup) "${conversation.memberUids.size} members"
                        else peerProfile?.let { "@${it.username}" } ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isGroup) {
                    TextButton(onClick = { showManageGroup = true }, modifier = Modifier.testTag("manage_group_button")) {
                        Text("Members")
                    }
                }
            }
        }

        // Messages list
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (val state = messagesState) {
                is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                }
                is UiState.Success -> {
                    val messages = state.data
                    if (messages.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "Send a message, photo, or voice note to start the conversation.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                val isMine = msg.senderId == currentUserId
                                val sender = profiles[msg.senderId]
                                val readByOthers = msg.readByUids.any { it != msg.senderId }
                                MessageBubble(
                                    message = msg,
                                    isMine = isMine,
                                    showSenderName = isGroup && !isMine,
                                    senderName = sender?.displayName ?: "Member",
                                    readByOthers = readByOthers,
                                    voicePlayer = voicePlayer,
                                    loadMedia = loadMedia,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!micError.isNullOrBlank()) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                    micError.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        // Composer
        Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surface) {
            if (isRecording) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Recording voice note · ${TimeFormatters.formatDurationMs(recordingElapsedMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        isRecording = false
                        voiceRecorder.stopAndDiscard()
                    }) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            isRecording = false
                            voiceRecorder.stopAndEncode()
                                .onSuccess { (b64, dur) ->
                                    onSendMessage(MessageKind.VOICE, null, b64, dur)
                                    micError = null
                                }
                                .onFailure { micError = it.message ?: "Voice note failed." }
                        },
                        modifier = Modifier.testTag("stop_send_voice_button"),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Send")
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                ) {
                    IconButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.testTag("chat_photo_button"),
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Send photo")
                    }
                    IconButton(
                        onClick = {
                            val uri = MediaUtils.createCameraCaptureUri(context)
                            cameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = "Take photo")
                    }
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { if (it.length <= 1000) textInput = it },
                        placeholder = { Text("Message…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).testTag("chat_text_input"),
                    )
                    Spacer(Modifier.width(4.dp))
                    if (textInput.isBlank()) {
                        IconButton(
                            onClick = {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    voiceRecorder.startRecording()
                                        .onSuccess {
                                            recordingStartMs = System.currentTimeMillis()
                                            recordingElapsedMs = 0L
                                            isRecording = true
                                            micError = null
                                        }
                                        .onFailure { micError = "Could not start microphone." }
                                } else {
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.testTag("chat_mic_button"),
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Record voice message", tint = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val payload = textInput.trim()
                                if (payload.isNotEmpty()) {
                                    onSendMessage(MessageKind.TEXT, payload, null, 0L)
                                    textInput = ""
                                }
                            },
                            modifier = Modifier.testTag("chat_send_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send message", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    if (showManageGroup) {
        var editedTitle by remember(conversation.title) { mutableStateOf(conversation.title.orEmpty()) }
        var selectedMembers by remember(conversation.memberUids) { mutableStateOf(conversation.memberUids.toSet()) }
        val allCandidates = (conversation.memberUids + socialGraph.friendUids + socialGraph.mutualUids - socialGraph.allHiddenUids).distinct()

        AlertDialog(
            onDismissRequest = { showManageGroup = false },
            title = { Text("Group members") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isAdmin) {
                        OutlinedTextField(
                            value = editedTitle,
                            onValueChange = { if (it.length <= 60) editedTitle = it },
                            label = { Text("Group name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    allCandidates.filter { it != currentUserId }.forEach { uid ->
                        val p = profiles[uid]
                        val inGroup = uid in selectedMembers
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            if (isAdmin) {
                                Checkbox(
                                    checked = inGroup,
                                    onCheckedChange = { on ->
                                        selectedMembers = if (on) selectedMembers + uid else selectedMembers - uid
                                    },
                                )
                            }
                            UserAvatar(profile = p, size = 32.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p?.displayName ?: "Member", style = MaterialTheme.typography.bodyMedium)
                                if (uid in conversation.adminUids) {
                                    Text("Admin", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (isAdmin) {
                    Button(onClick = {
                        onUpdateGroup(editedTitle, selectedMembers.toList())
                        showManageGroup = false
                    }) {
                        Text("Save")
                    }
                } else {
                    TextButton(onClick = { showManageGroup = false }) { Text("Close") }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showManageGroup = false
                    onLeaveGroup()
                    onBack()
                }) {
                    Text("Leave group", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    showSenderName: Boolean,
    senderName: String,
    readByOthers: Boolean,
    voicePlayer: VoiceNotePlayer,
    loadMedia: suspend (String) -> MediaItem?,
) {
    val bgColor = if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fgColor = if (isMine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val kind = MessageKind.fromKey(message.kind)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
    ) {
        if (showSenderName) {
            Text(
                text = senderName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMine) 18.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 18.dp,
            ),
            modifier = Modifier.widthIn(max = 290.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                when (kind) {
                    MessageKind.TEXT -> Text(
                        text = message.text.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = fgColor,
                    )
                    MessageKind.PHOTO -> if (!message.mediaId.isNullOrBlank()) {
                        RemoteMediaPhoto(
                            mediaId = message.mediaId,
                            loadMedia = loadMedia,
                            contentDescription = "Shared photo message",
                            modifier = Modifier.widthIn(min = 180.dp, max = 250.dp),
                        )
                    }
                    MessageKind.VOICE -> if (!message.mediaId.isNullOrBlank()) {
                        VoiceNoteBubbleContent(
                            mediaId = message.mediaId,
                            durationMs = message.voiceDurationMs,
                            isMine = isMine,
                            voicePlayer = voicePlayer,
                            loadMedia = loadMedia,
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(
                        text = TimeFormatters.clockTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = fgColor.copy(alpha = 0.72f),
                    )
                    if (isMine) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = if (readByOthers) Icons.Rounded.DoneAll else Icons.Rounded.Done,
                            contentDescription = if (readByOthers) "Read" else "Sent",
                            tint = if (readByOthers) fgColor else fgColor.copy(alpha = 0.65f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}
