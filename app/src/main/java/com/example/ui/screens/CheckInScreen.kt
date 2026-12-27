package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.MediaUtils
import com.example.core.TimeFormatters
import com.example.data.model.AudienceType
import com.example.data.model.CheckInActivityPresets
import com.example.data.model.PendingPrompt
import com.example.data.model.PrivateUserSettings
import com.example.data.model.UserProfile
import com.example.ui.components.UserAvatar
import com.example.ui.viewmodel.SocialGraphState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckInScreen(
    prompt: PendingPrompt?,
    settings: PrivateUserSettings,
    socialGraph: SocialGraphState,
    profiles: Map<String, UserProfile>,
    isBusy: Boolean,
    onSubmit: (
        promptId: String,
        emoji: String?,
        text: String?,
        photoBase64: String?,
        audienceType: AudienceType,
        selectedUids: Set<String>,
        promptedAtMs: Long?,
        deadlineAtMs: Long?,
    ) -> Unit,
    onSkip: (promptId: String, promptedAtMs: Long?, deadlineAtMs: Long?) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val effectivePromptId = remember(prompt?.promptId) {
        prompt?.promptId ?: "manual_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
    }

    var selectedEmoji by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var photoBase64 by remember { mutableStateOf<String?>(null) }
    var audience by remember { mutableStateOf(AudienceType.fromKey(settings.defaultAudience)) }
    var selectedPeople by remember { mutableStateOf(settings.selectedFriendUids.toSet()) }
    var mediaError by remember { mutableStateOf<String?>(null) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(prompt?.deadlineAtMs) {
        while (prompt != null && nowMs < prompt.deadlineAtMs) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                MediaUtils.compressUriToBase64(context, uri)
                    .onSuccess { photoBase64 = it; mediaError = null }
                    .onFailure { mediaError = it.message ?: "Could not load photo." }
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
                    .onSuccess { photoBase64 = it; mediaError = null }
                    .onFailure { mediaError = it.message ?: "Could not process photo." }
            }
        }
    }

    val previewBitmap = remember(photoBase64) {
        MediaUtils.decodeBase64Bitmap("draft_${photoBase64.hashCode()}", photoBase64)
    }
    val previewBanner = if (LocalInspectionMode.current) painterResource(R.drawable.img_checkin_prompt) else null

    val selectablePeople = remember(socialGraph, profiles) {
        (socialGraph.mutualUids + socialGraph.friendUids - socialGraph.allHiddenUids).toList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Soft sunlit banner header
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = R.drawable.img_checkin_prompt,
                contentDescription = "Check-in prompt banner",
                placeholder = previewBanner,
                error = previewBanner,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(148.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .background(Color.Black.copy(alpha = 0.16f)),
            )
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .testTag("checkin_back_button"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                if (prompt != null) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text(
                                text = TimeFormatters.formatRemaining(prompt.deadlineAtMs, nowMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    text = "What are you doing right now?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Emoji activity selector (optional)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Pick an activity (optional)", style = MaterialTheme.typography.titleSmall)
                    if (selectedEmoji != null) {
                        TextButton(onClick = { selectedEmoji = null }) { Text("Clear") }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CheckInActivityPresets.options.forEach { option ->
                        val active = selectedEmoji == option.emoji
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .then(
                                    if (active) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                                    else Modifier
                                )
                                .clickable { selectedEmoji = if (active) null else option.emoji }
                                .testTag("emoji_opt_${option.label.lowercase().replace(" ", "_")}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(option.emoji, fontSize = 18.sp)
                                Text(
                                    option.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // Short note (optional)
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 280) note = it },
                label = { Text("Add a short note (optional)") },
                placeholder = { Text("Grabbing an iced oat latte before heading out…") },
                maxLines = 3,
                supportingText = { Text("${note.length}/280") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("checkin_note_input"),
            )

            // Photo attachment (optional) — zero-permission Photo Picker & FileProvider Camera
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add a photo (optional)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val uri = MediaUtils.createCameraCaptureUri(context)
                            cameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("checkin_camera_button"),
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera")
                    }
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("checkin_gallery_button"),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery")
                    }
                }
                if (!mediaError.isNullOrBlank()) {
                    Text(mediaError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (previewBitmap != null) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Selected check-in photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                                .clip(RoundedCornerShape(18.dp)),
                        )
                        IconButton(
                            onClick = { photoBase64 = null },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.55f)),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove photo", tint = Color.White)
                        }
                    }
                }
            }

            // Audience selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Who can see this check-in?", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AudienceType.entries.forEach { option ->
                        val icon = when (option) {
                            AudienceType.MUTUALS -> Icons.Rounded.People
                            AudienceType.FRIENDS -> Icons.Rounded.Group
                            AudienceType.SELECTED -> Icons.Rounded.Person
                            AudienceType.PRIVATE -> Icons.Rounded.Lock
                        }
                        FilterChip(
                            selected = audience == option,
                            onClick = { audience = option },
                            label = { Text(option.label) },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("audience_${option.key}"),
                        )
                    }
                }

                if (audience == AudienceType.SELECTED) {
                    if (selectablePeople.isEmpty()) {
                        Text(
                            "Add friends or mutual followers first to pick specific viewers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                selectablePeople.forEach { uid ->
                                    val p = profiles[uid]
                                    val checked = uid in selectedPeople
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                selectedPeople = if (checked) selectedPeople - uid else selectedPeople + uid
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { on ->
                                                selectedPeople = if (on) selectedPeople + uid else selectedPeople - uid
                                            },
                                        )
                                        UserAvatar(profile = p, size = 32.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text(p?.displayName ?: "User", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom actions: Skip or Share (all response options optional!)
        Surface(
            tonalElevation = 3.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onSkip(effectivePromptId, prompt?.promptedAtMs, prompt?.deadlineAtMs)
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(52.dp).testTag("skip_checkin_button"),
                ) {
                    Text("Skip")
                }
                Button(
                    onClick = {
                        onSubmit(
                            effectivePromptId,
                            selectedEmoji,
                            note.takeIf { it.isNotBlank() },
                            photoBase64,
                            audience,
                            selectedPeople,
                            prompt?.promptedAtMs,
                            prompt?.deadlineAtMs,
                        )
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.6f).height(52.dp).testTag("share_checkin_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else {
                        Text(
                            if (selectedEmoji == null && note.isBlank() && photoBase64 == null) "Check in"
                            else "Share check-in",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
