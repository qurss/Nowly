package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.TimeFormatters
import com.example.core.UiState
import com.example.data.model.AudienceType
import com.example.data.model.CheckIn
import com.example.data.model.CheckInStatus
import com.example.data.model.MediaItem
import com.example.data.model.PendingPrompt
import com.example.data.model.UserProfile
import com.example.ui.components.AudienceBadge
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.RemoteMediaPhoto
import com.example.ui.components.ReportUserDialog
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalNowlyColors
import com.example.ui.viewmodel.SocialGraphState
import kotlinx.coroutines.delay

@Composable
fun HomeNowScreen(
    currentUserId: String,
    myProfile: UserProfile?,
    checkInsState: UiState<List<CheckIn>>,
    profiles: Map<String, UserProfile>,
    socialGraph: SocialGraphState,
    pendingPrompt: PendingPrompt?,
    nextScheduledAtMs: Long,
    loadMedia: suspend (String) -> MediaItem?,
    onOpenCheckIn: (PendingPrompt?) -> Unit,
    onOpenChat: (peerUid: String) -> Unit,
    onOpenCircle: () -> Unit,
    onBlockUser: (String) -> Unit,
    onReportUser: (uid: String, reason: String, details: String, checkinId: String?) -> Unit,
    onMarkPromptMissed: (PendingPrompt) -> Unit,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pendingPrompt?.promptId) {
        while (pendingPrompt != null) {
            nowMs = System.currentTimeMillis()
            if (nowMs > pendingPrompt.deadlineAtMs) {
                onMarkPromptMissed(pendingPrompt)
                break
            }
            delay(1000L)
        }
    }

    var reportTarget by remember { mutableStateOf<Pair<UserProfile, String?>?>(null) }
    var blockTarget by remember { mutableStateOf<UserProfile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Editorial header answering "What are my friends doing right now?"
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "RIGHT NOW",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Your circle",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                if (nextScheduledAtMs > System.currentTimeMillis()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = TimeFormatters.formatRemaining(nextScheduledAtMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Active spontaneous prompt banner when pending
        if (pendingPrompt != null && nowMs <= pendingPrompt.deadlineAtMs) {
            item {
                AnimatedVisibility(visible = true, enter = fadeIn() + slideInVertically()) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        Color(0xFFFF8A4C),
                                    )
                                )
                            )
                            .clickable { onOpenCheckIn(pendingPrompt) }
                            .testTag("pending_prompt_banner"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(18.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.22f),
                                modifier = Modifier.size(48.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "What are you doing right now?",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Spontaneous check-in · ${TimeFormatters.formatRemaining(pendingPrompt.deadlineAtMs, nowMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text(
                                    text = "Answer",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // My current status quick card
        item {
            val myLatest = (checkInsState as? UiState.Success)?.data
                ?.firstOrNull { it.authorId == currentUserId }
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenCheckIn(pendingPrompt) }
                    .testTag("my_status_card"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp),
                ) {
                    UserAvatar(profile = myProfile, size = 46.dp, borderColor = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = myProfile?.displayName ?: "You",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (myLatest != null && CheckInStatus.fromKey(myLatest.status) == CheckInStatus.RESPONDED) {
                            val summary = listOfNotNull(myLatest.emoji, myLatest.text).joinToString(" ")
                                .ifBlank { "Shared a photo" }
                            Text(
                                text = "$summary · ${TimeFormatters.relativeTime(myLatest.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = "Tap to share what you're doing right now",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                "Check in",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }

        when (checkInsState) {
            is UiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = checkInsState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            is UiState.Success -> {
                val visibleList = checkInsState.data.filter { it.authorId !in socialGraph.allHiddenUids }
                // Group latest check-in per person (friends + mutuals)
                val latestByAuthor = visibleList
                    .filter { it.authorId != currentUserId }
                    .groupBy { it.authorId }
                    .mapValues { (_, list) -> list.first() }

                val circlePeopleUids = (socialGraph.mutualUids + socialGraph.friendUids + latestByAuthor.keys)
                    .filter { it != currentUserId && it !in socialGraph.allHiddenUids }
                    .sortedByDescending { latestByAuthor[it]?.createdAt?.toDate()?.time ?: 0L }

                if (circlePeopleUids.isEmpty()) {
                    item {
                        EmptyArtworkState(
                            drawableRes = R.drawable.img_empty_circle,
                            title = "Your circle is quiet for now",
                            subtitle = "Add friends or follow each other mutually by @username to see what they're up to throughout the day.",
                            actionLabel = "Find friends",
                            onAction = onOpenCircle,
                        )
                    }
                } else {
                    item {
                        Text(
                            text = "Friends & mutuals (${circlePeopleUids.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(circlePeopleUids, key = { it }) { uid ->
                        val profile = profiles[uid]
                        val checkIn = latestByAuthor[uid]
                        FriendActivityCard(
                            profile = profile,
                            uid = uid,
                            checkIn = checkIn,
                            isFriend = uid in socialGraph.friendUids,
                            isMutual = uid in socialGraph.mutualUids,
                            loadMedia = loadMedia,
                            onMessage = { onOpenChat(uid) },
                            onBlock = { if (profile != null) blockTarget = profile },
                            onReport = { if (profile != null) reportTarget = profile to checkIn?.id },
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(76.dp)) }
    }

    reportTarget?.let { (target, checkinId) ->
        ReportUserDialog(
            targetName = target.displayName.ifBlank { "@${target.username}" },
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                onReportUser(target.uid, reason, details, checkinId)
                reportTarget = null
            },
        )
    }

    blockTarget?.let { target ->
        ConfirmActionDialog(
            title = "Block ${target.displayName}?",
            body = "They won't be able to see your future check-ins, follow you, or send friend requests.",
            confirmLabel = "Block",
            isDestructive = true,
            onDismiss = { blockTarget = null },
            onConfirm = {
                onBlockUser(target.uid)
                blockTarget = null
            },
        )
    }
}

@Composable
private fun FriendActivityCard(
    profile: UserProfile?,
    uid: String,
    checkIn: CheckIn?,
    isFriend: Boolean,
    isMutual: Boolean,
    loadMedia: suspend (String) -> MediaItem?,
    onMessage: () -> Unit,
    onBlock: () -> Unit,
    onReport: () -> Unit,
) {
    val semantic = LocalNowlyColors.current
    var menuExpanded by remember { mutableStateOf(false) }
    val status = checkIn?.let { CheckInStatus.fromKey(it.status) } ?: CheckInStatus.NOT_RESPONDED

    val (statusLabel, statusColor, statusBg, statusIcon) = when (status) {
        CheckInStatus.RESPONDED -> Quad(
            TimeFormatters.relativeTime(checkIn?.createdAt),
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.secondaryContainer,
            Icons.Rounded.CheckCircle,
        )
        CheckInStatus.SKIPPED -> Quad(
            "Skipped · ${TimeFormatters.relativeTime(checkIn?.createdAt)}",
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            Icons.Rounded.SkipNext,
        )
        CheckInStatus.NOT_RESPONDED -> Quad(
            "Not responded",
            semantic.warning,
            semantic.warningContainer,
            Icons.Rounded.Schedule,
        )
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth().testTag("friend_card_$uid"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                UserAvatar(
                    profile = profile,
                    size = 48.dp,
                    borderColor = if (status == CheckInStatus.RESPONDED) MaterialTheme.colorScheme.secondary else null,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = profile?.displayName ?: "Friend",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isFriend) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    "Friend",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        } else if (isMutual) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    "Mutual",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = if (profile != null) "@${profile.username}" else "Loading profile…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(onClick = onMessage, modifier = Modifier.testTag("message_user_$uid")) {
                    Icon(
                        Icons.Rounded.ChatBubbleOutline,
                        contentDescription = "Message ${profile?.displayName ?: "friend"}",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Report") },
                            leadingIcon = { Icon(Icons.Rounded.Flag, contentDescription = null) },
                            onClick = { menuExpanded = false; onReport() },
                        )
                        DropdownMenuItem(
                            text = { Text("Block", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuExpanded = false; onBlock() },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Response status pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = statusBg,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(14.dp))
                        Text(statusLabel, style = MaterialTheme.typography.labelSmall, color = statusColor)
                    }
                }
                if (checkIn != null) {
                    AudienceBadge(AudienceType.fromKey(checkIn.audienceType))
                }
            }

            if (checkIn != null && status == CheckInStatus.RESPONDED) {
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!checkIn.emoji.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        ) {
                            Text(
                                text = checkIn.emoji,
                                fontSize = 28.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (!checkIn.text.isNullOrBlank()) {
                        Text(
                            text = checkIn.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!checkIn.mediaId.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    RemoteMediaPhoto(
                        mediaId = checkIn.mediaId,
                        loadMedia = loadMedia,
                        contentDescription = "Check-in photo from ${profile?.displayName ?: "friend"}",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (status == CheckInStatus.NOT_RESPONDED) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Hasn't answered the latest check-in yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
