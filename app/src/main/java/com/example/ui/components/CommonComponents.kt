package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.MediaUtils
import com.example.core.TimeFormatters
import com.example.core.VoiceNotePlayer
import com.example.data.model.AudienceType
import com.example.data.model.MediaItem
import com.example.data.model.UserProfile

fun parseHexColor(hex: String?, fallback: Color = Color(0xFFFF5A3C)): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex ?: "#FF5A3C"))
    } catch (_: Exception) {
        fallback
    }
}

@Composable
fun UserAvatar(
    profile: UserProfile?,
    size: Dp = 44.dp,
    borderColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val bgColor = parseHexColor(profile?.avatarColorHex, MaterialTheme.colorScheme.primary)
    val bitmap = remember(profile?.uid, profile?.avatarBase64) {
        MediaUtils.decodeBase64Bitmap("avatar_${profile?.uid}_${profile?.avatarBase64?.hashCode()}", profile?.avatarBase64)
    }
    val initials = remember(profile?.displayName, profile?.username) {
        val raw = profile?.displayName?.ifBlank { profile.username }.orEmpty().trim()
        raw.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "N" }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor)
            .then(
                if (borderColor != null) Modifier.border(2.dp, borderColor, CircleShape)
                else Modifier
            ),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "${profile?.displayName ?: "User"} profile picture",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else {
            Text(
                text = initials,
                color = Color.White,
                style = if (size >= 52.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun RemoteMediaPhoto(
    mediaId: String,
    loadMedia: suspend (String) -> MediaItem?,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    var media by remember(mediaId) { mutableStateOf<MediaItem?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }

    LaunchedEffect(mediaId) {
        loading = true
        media = loadMedia(mediaId)
        loading = false
    }

    val bitmap = remember(media?.id, media?.dataBase64) {
        media?.let { MediaUtils.decodeBase64Bitmap(it.id, it.dataBase64) }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f),
            )
            loading -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().height(160.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
            else -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().height(120.dp),
            ) {
                Text(
                    "Photo unavailable",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun VoiceNoteBubbleContent(
    mediaId: String,
    durationMs: Long,
    isMine: Boolean,
    voicePlayer: VoiceNotePlayer,
    loadMedia: suspend (String) -> MediaItem?,
) {
    var isPlaying by remember(mediaId) { mutableStateOf(false) }
    var isLoading by remember(mediaId) { mutableStateOf(false) }
    val tint = if (isMine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 2.dp),
    ) {
        IconButton(
            onClick = {
                if (isPlaying) {
                    voicePlayer.stop()
                    isPlaying = false
                } else {
                    isLoading = true
                }
            },
            modifier = Modifier.testTag("voice_play_$mediaId"),
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = tint, strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice message" else "Play voice message",
                    tint = tint,
                )
            }
        }
        LaunchedEffect(isLoading) {
            if (isLoading) {
                val item = loadMedia(mediaId)
                isLoading = false
                if (item != null) {
                    voicePlayer.togglePlay(mediaId, item.dataBase64) {
                        isPlaying = false
                    }.onSuccess { playing ->
                        isPlaying = playing
                    }
                }
            }
        }
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                val heights = listOf(8, 16, 12, 22, 14, 19, 10, 17, 13, 20, 9, 15)
                heights.forEach { h ->
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(h.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(tint.copy(alpha = if (isPlaying) 0.95f else 0.5f)),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Voice note · ${TimeFormatters.formatDurationMs(durationMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = tint.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
fun AudienceBadge(audienceType: AudienceType, modifier: Modifier = Modifier) {
    val icon = when (audienceType) {
        AudienceType.MUTUALS -> Icons.Rounded.People
        AudienceType.FRIENDS -> Icons.Rounded.Group
        AudienceType.SELECTED -> Icons.Rounded.Person
        AudienceType.PRIVATE -> Icons.Rounded.Lock
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = audienceType.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EmptyArtworkState(
    drawableRes: Int,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val previewPainter = if (LocalInspectionMode.current) painterResource(drawableRes) else null
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp),
    ) {
        AsyncImage(
            model = drawableRes,
            contentDescription = title,
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(24.dp)),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Button(onClick = onAction, modifier = Modifier.testTag("empty_state_action")) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun ReportUserDialog(
    targetName: String,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String) -> Unit,
) {
    val reasons = listOf("Harassment", "Spam or unwanted requests", "Inappropriate content", "Impersonation", "Other")
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report $targetName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Choose a reason for your report. Reports are confidential.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                reasons.forEach { reason ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedReason = reason }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = selectedReason == reason, onClick = { selectedReason = reason })
                        Text(reason, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = details,
                    onValueChange = { if (it.length <= 500) details = it },
                    label = { Text("Extra details (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("report_details_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details) },
                modifier = Modifier.testTag("submit_report_button"),
            ) {
                Text("Submit report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun ConfirmActionDialog(
    title: String,
    body: String,
    confirmLabel: String,
    isDestructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (isDestructive) androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ) else androidx.compose.material3.ButtonDefaults.buttonColors(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
