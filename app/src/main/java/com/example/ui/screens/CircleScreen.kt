package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.core.UiState
import com.example.data.model.FriendRequest
import com.example.data.model.UserProfile
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.ReportUserDialog
import com.example.ui.components.UserAvatar
import com.example.ui.viewmodel.SocialGraphState

private enum class CircleTab(val label: String) {
    MUTUALS("Mutuals"),
    FRIENDS("Friends"),
    REQUESTS("Requests"),
    FOLLOWS("Following"),
}

@Composable
fun CircleScreen(
    currentUserId: String,
    socialGraph: SocialGraphState,
    profiles: Map<String, UserProfile>,
    searchResult: UiState<UserProfile?>,
    onSearchUsername: (String) -> Unit,
    onClearSearch: () -> Unit,
    onFollow: (String) -> Unit,
    onUnfollow: (String) -> Unit,
    onSendFriendRequest: (String) -> Unit,
    onRespondRequest: (FriendRequest, Boolean) -> Unit,
    onCancelRequest: (FriendRequest) -> Unit,
    onRemoveFriend: (String) -> Unit,
    onBlockUser: (String) -> Unit,
    onReportUser: (String, String, String) -> Unit,
    onOpenChat: (String) -> Unit,
) {
    var tab by remember { mutableStateOf(CircleTab.MUTUALS) }
    var searchQuery by remember { mutableStateOf("") }
    var reportTarget by remember { mutableStateOf<UserProfile?>(null) }
    var blockTarget by remember { mutableStateOf<UserProfile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = "CONNECTIONS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(2.dp))
                Text("Circle", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Mutual following and accepted friendships are managed independently.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Exact @username lookup bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Find by exact @username") },
                placeholder = { Text("alex_m") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    Row {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = ""; onClearSearch() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                        IconButton(
                            onClick = { onSearchUsername(searchQuery) },
                            modifier = Modifier.testTag("circle_search_button"),
                        ) {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = "Search user", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchUsername(searchQuery) }),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("circle_search_input"),
            )
        }

        // Search result card
        when (searchResult) {
            is UiState.Loading -> item {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            is UiState.Error -> item {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(searchResult.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }
            is UiState.Success -> {
                val found = searchResult.data
                if (found != null && found.uid != currentUserId) {
                    item {
                        PersonRelationshipCard(
                            profile = found,
                            isFollowing = found.uid in socialGraph.followingUids,
                            isFollower = found.uid in socialGraph.followerUids,
                            isFriend = found.uid in socialGraph.friendUids,
                            hasOutgoingReq = socialGraph.outgoingRequests.any { it.toUid == found.uid },
                            onFollow = { onFollow(found.uid) },
                            onUnfollow = { onUnfollow(found.uid) },
                            onSendFriendRequest = { onSendFriendRequest(found.uid) },
                            onRemoveFriend = { onRemoveFriend(found.uid) },
                            onOpenChat = { onOpenChat(found.uid) },
                            onReport = { reportTarget = found },
                            onBlock = { blockTarget = found },
                        )
                    }
                } else if (searchQuery.isNotBlank() && found == null) {
                    item {
                        Text(
                            "No user found with that exact @username.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Tabs
        item {
            val reqBadge = socialGraph.incomingRequests.size
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CircleTab.entries) { item ->
                    val label = when (item) {
                        CircleTab.MUTUALS -> "Mutuals (${socialGraph.mutualUids.size})"
                        CircleTab.FRIENDS -> "Friends (${socialGraph.friendUids.size})"
                        CircleTab.REQUESTS -> if (reqBadge > 0) "Requests ($reqBadge)" else "Requests"
                        CircleTab.FOLLOWS -> "Following (${socialGraph.followingUids.size})"
                    }
                    FilterChip(
                        selected = tab == item,
                        onClick = { tab = item },
                        label = { Text(label) },
                        modifier = Modifier.testTag("circle_tab_${item.name.lowercase()}"),
                    )
                }
            }
        }

        when (tab) {
            CircleTab.MUTUALS -> {
                val list = socialGraph.mutualUids.filter { it !in socialGraph.allHiddenUids }.toList()
                if (list.isEmpty()) {
                    item { EmptyCircleHint("No mutual followers yet. When you and someone follow each other, they appear here.") }
                } else {
                    items(list, key = { "mut_$it" }) { uid ->
                        val p = profiles[uid]
                        if (p != null) {
                            PersonRelationshipCard(
                                profile = p,
                                isFollowing = true,
                                isFollower = true,
                                isFriend = uid in socialGraph.friendUids,
                                hasOutgoingReq = socialGraph.outgoingRequests.any { it.toUid == uid },
                                onFollow = {},
                                onUnfollow = { onUnfollow(uid) },
                                onSendFriendRequest = { onSendFriendRequest(uid) },
                                onRemoveFriend = { onRemoveFriend(uid) },
                                onOpenChat = { onOpenChat(uid) },
                                onReport = { reportTarget = p },
                                onBlock = { blockTarget = p },
                            )
                        }
                    }
                }
            }

            CircleTab.FRIENDS -> {
                val list = socialGraph.friendUids.filter { it !in socialGraph.allHiddenUids }.toList()
                if (list.isEmpty()) {
                    item { EmptyCircleHint("No accepted friends yet. Send a friend request to connect beyond following.") }
                } else {
                    items(list, key = { "fr_$it" }) { uid ->
                        val p = profiles[uid]
                        if (p != null) {
                            PersonRelationshipCard(
                                profile = p,
                                isFollowing = uid in socialGraph.followingUids,
                                isFollower = uid in socialGraph.followerUids,
                                isFriend = true,
                                hasOutgoingReq = false,
                                onFollow = { onFollow(uid) },
                                onUnfollow = { onUnfollow(uid) },
                                onSendFriendRequest = {},
                                onRemoveFriend = { onRemoveFriend(uid) },
                                onOpenChat = { onOpenChat(uid) },
                                onReport = { reportTarget = p },
                                onBlock = { blockTarget = p },
                            )
                        }
                    }
                }
            }

            CircleTab.REQUESTS -> {
                if (socialGraph.incomingRequests.isEmpty() && socialGraph.outgoingRequests.isEmpty()) {
                    item { EmptyCircleHint("No pending incoming or outgoing friend requests.") }
                } else {
                    if (socialGraph.incomingRequests.isNotEmpty()) {
                        item { Text("Incoming", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(socialGraph.incomingRequests, key = { "in_${it.id}" }) { req ->
                            val p = profiles[req.fromUid]
                            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                ) {
                                    UserAvatar(profile = p, size = 42.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(p?.displayName ?: "User", style = MaterialTheme.typography.titleSmall)
                                        Text(p?.let { "@${it.username}" } ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    OutlinedButton(onClick = { onRespondRequest(req, false) }) { Text("Decline") }
                                    Spacer(Modifier.width(6.dp))
                                    Button(onClick = { onRespondRequest(req, true) }) { Text("Accept") }
                                }
                            }
                        }
                    }
                    if (socialGraph.outgoingRequests.isNotEmpty()) {
                        item { Text("Sent", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(socialGraph.outgoingRequests, key = { "out_${it.id}" }) { req ->
                            val p = profiles[req.toUid]
                            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                ) {
                                    UserAvatar(profile = p, size = 42.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(p?.displayName ?: "User", style = MaterialTheme.typography.titleSmall)
                                        Text("Pending approval", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    OutlinedButton(onClick = { onCancelRequest(req) }) { Text("Cancel") }
                                }
                            }
                        }
                    }
                }
            }

            CircleTab.FOLLOWS -> {
                val combined = (socialGraph.followingUids + socialGraph.followerUids - socialGraph.allHiddenUids).toList()
                if (combined.isEmpty()) {
                    item { EmptyCircleHint("You aren't following anyone yet. Search by exact @username above.") }
                } else {
                    items(combined, key = { "fl_$it" }) { uid ->
                        val p = profiles[uid]
                        if (p != null) {
                            PersonRelationshipCard(
                                profile = p,
                                isFollowing = uid in socialGraph.followingUids,
                                isFollower = uid in socialGraph.followerUids,
                                isFriend = uid in socialGraph.friendUids,
                                hasOutgoingReq = socialGraph.outgoingRequests.any { it.toUid == uid },
                                onFollow = { onFollow(uid) },
                                onUnfollow = { onUnfollow(uid) },
                                onSendFriendRequest = { onSendFriendRequest(uid) },
                                onRemoveFriend = { onRemoveFriend(uid) },
                                onOpenChat = { onOpenChat(uid) },
                                onReport = { reportTarget = p },
                                onBlock = { blockTarget = p },
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    reportTarget?.let { target ->
        ReportUserDialog(
            targetName = target.displayName,
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                onReportUser(target.uid, reason, details)
                reportTarget = null
            },
        )
    }

    blockTarget?.let { target ->
        ConfirmActionDialog(
            title = "Block ${target.displayName}?",
            body = "Blocking removes follow and friend connections and hides future activity.",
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
private fun PersonRelationshipCard(
    profile: UserProfile,
    isFollowing: Boolean,
    isFollower: Boolean,
    isFriend: Boolean,
    hasOutgoingReq: Boolean,
    onFollow: () -> Unit,
    onUnfollow: () -> Unit,
    onSendFriendRequest: () -> Unit,
    onRemoveFriend: () -> Unit,
    onOpenChat: () -> Unit,
    onReport: () -> Unit,
    onBlock: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(profile = profile, size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "@${profile.username}" + when {
                            isFollowing && isFollower -> " · Mutual"
                            isFollower -> " · Follows you"
                            isFollowing -> " · Following"
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onOpenChat) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = "Message", tint = MaterialTheme.colorScheme.primary)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (isFriend) {
                            DropdownMenuItem(
                                text = { Text("Remove friend") },
                                onClick = { menuOpen = false; onRemoveFriend() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Report") },
                            leadingIcon = { Icon(Icons.Rounded.Flag, contentDescription = null) },
                            onClick = { menuOpen = false; onReport() },
                        )
                        DropdownMenuItem(
                            text = { Text("Block", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; onBlock() },
                        )
                    }
                }
            }
            if (profile.bio.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(profile.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isFollowing) {
                    OutlinedButton(onClick = onUnfollow, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Following")
                    }
                } else {
                    Button(onClick = onFollow, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Follow")
                    }
                }
                when {
                    isFriend -> OutlinedButton(onClick = onRemoveFriend, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Friends")
                    }
                    hasOutgoingReq -> OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Requested")
                    }
                    else -> OutlinedButton(onClick = onSendFriendRequest, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Add friend")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCircleHint(text: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp),
        )
    }
}
