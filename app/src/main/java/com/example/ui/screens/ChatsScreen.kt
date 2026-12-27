package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.TimeFormatters
import com.example.core.UiState
import com.example.data.model.Conversation
import com.example.data.model.UserProfile
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.UserAvatar
import com.example.ui.viewmodel.SocialGraphState

@Composable
fun ChatsScreen(
    currentUserId: String,
    conversationsState: UiState<List<Conversation>>,
    profiles: Map<String, UserProfile>,
    socialGraph: SocialGraphState,
    onOpenConversation: (Conversation) -> Unit,
    onCreateGroup: (title: String, memberUids: List<String>) -> Unit,
    onOpenCircle: () -> Unit,
) {
    var showCreateGroup by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "MESSAGES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.height(2.dp))
                Text("Chats", style = MaterialTheme.typography.headlineLarge)
            }
            OutlinedButton(
                onClick = { showCreateGroup = true },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp).testTag("create_group_button"),
            ) {
                Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New group")
            }
        }

        when (conversationsState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(conversationsState.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                val list = conversationsState.data.filter { conv ->
                    if (conv.kind == "direct") {
                        val peer = conv.memberUids.firstOrNull { it != currentUserId }
                        peer == null || peer !in socialGraph.allHiddenUids
                    } else true
                }
                if (list.isEmpty()) {
                    EmptyArtworkState(
                        drawableRes = R.drawable.img_empty_circle,
                        title = "No messages yet",
                        subtitle = "Start a private chat with a friend or create a group conversation for your circle.",
                        actionLabel = "Go to Circle",
                        onAction = onOpenCircle,
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(list, key = { it.id }) { conv ->
                            val isGroup = conv.kind == "group"
                            val peerUid = conv.memberUids.firstOrNull { it != currentUserId }
                            val peerProfile = peerUid?.let { profiles[it] }
                            val title = if (isGroup) conv.title ?: "Group chat"
                            else peerProfile?.displayName ?: "Direct chat"
                            val isUnread = currentUserId !in conv.readByUids && conv.lastMessageSenderId != null &&
                                conv.lastMessageSenderId != currentUserId

                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isUnread) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.surface,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenConversation(conv) }
                                    .testTag("chat_row_${conv.id}"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(14.dp),
                                ) {
                                    if (isGroup) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            modifier = Modifier.size(48.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.Group,
                                                    contentDescription = "Group chat",
                                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                                )
                                            }
                                        }
                                    } else {
                                        UserAvatar(profile = peerProfile, size = 48.dp)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = TimeFormatters.relativeTime(conv.lastMessageAt ?: conv.updatedAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isUnread) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = conv.lastMessageText ?: if (isGroup) "${conv.memberUids.size} members" else "Say hi!",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isUnread) MaterialTheme.colorScheme.onSurface
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (isUnread) {
                                                Spacer(Modifier.width(8.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            }
        }
    }

    if (showCreateGroup) {
        val candidateUids = (socialGraph.friendUids + socialGraph.mutualUids - socialGraph.allHiddenUids).toList()
        var groupTitle by remember { mutableStateOf("") }
        var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

        AlertDialog(
            onDismissRequest = { showCreateGroup = false },
            title = { Text("Create group chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = groupTitle,
                        onValueChange = { if (it.length <= 60) groupTitle = it },
                        label = { Text("Group name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("group_title_input"),
                    )
                    if (candidateUids.isEmpty()) {
                        Text(
                            "Add friends or mutual followers first to include them in a group.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text("Select members", style = MaterialTheme.typography.labelLarge)
                        candidateUids.forEach { uid ->
                            val p = profiles[uid]
                            val checked = uid in selected
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selected = if (checked) selected - uid else selected + uid }
                                    .padding(vertical = 4.dp),
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { on -> selected = if (on) selected + uid else selected - uid },
                                )
                                UserAvatar(profile = p, size = 32.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(p?.displayName ?: "User", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateGroup(groupTitle, selected.toList())
                        showCreateGroup = false
                    },
                    enabled = groupTitle.trim().isNotEmpty() && selected.isNotEmpty(),
                    modifier = Modifier.testTag("confirm_create_group_button"),
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroup = false }) { Text("Cancel") }
            },
        )
    }
}
