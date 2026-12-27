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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.TimeFormatters
import com.example.core.UiState
import com.example.data.model.AudienceType
import com.example.data.model.CheckIn
import com.example.data.model.CheckInStatus
import com.example.data.model.MediaItem
import com.example.data.model.UserProfile
import com.example.ui.components.AudienceBadge
import com.example.ui.components.EmptyArtworkState
import com.example.ui.components.RemoteMediaPhoto
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalNowlyColors
import com.example.ui.viewmodel.SocialGraphState

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    FRIENDS("Friends"),
    MUTUALS("Mutuals"),
    MINE("Mine"),
}

@Composable
fun HistoryScreen(
    currentUserId: String,
    checkInsState: UiState<List<CheckIn>>,
    profiles: Map<String, UserProfile>,
    socialGraph: SocialGraphState,
    loadMedia: suspend (String) -> MediaItem?,
    onDeleteCheckIn: (String) -> Unit,
) {
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    val semantic = LocalNowlyColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = "ACTIVITY TIMELINE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "History",
                style = MaterialTheme.typography.headlineLarge,
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(HistoryFilter.entries) { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                        modifier = Modifier.testTag("history_filter_${item.name.lowercase()}"),
                    )
                }
            }
        }

        when (checkInsState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(checkInsState.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                val filtered = checkInsState.data
                    .filter { it.authorId !in socialGraph.allHiddenUids }
                    .filter { checkIn ->
                        when (filter) {
                            HistoryFilter.ALL -> true
                            HistoryFilter.FRIENDS -> checkIn.authorId in socialGraph.friendUids
                            HistoryFilter.MUTUALS -> checkIn.authorId in socialGraph.mutualUids
                            HistoryFilter.MINE -> checkIn.authorId == currentUserId
                        }
                    }

                if (filtered.isEmpty()) {
                    EmptyArtworkState(
                        drawableRes = R.drawable.img_empty_circle,
                        title = "No check-ins here yet",
                        subtitle = "Previous check-ins, skipped prompts, and unanswered deadlines appear chronologically here.",
                    )
                } else {
                    val grouped = filtered.groupBy { TimeFormatters.dateHeader(it.createdAt) }
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        grouped.forEach { (dateLabel, entries) ->
                            item(key = "hdr_$dateLabel") {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                )
                            }
                            items(entries, key = { it.id }) { checkIn ->
                                val author = profiles[checkIn.authorId]
                                val status = CheckInStatus.fromKey(checkIn.status)
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            UserAvatar(profile = author, size = 38.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (checkIn.authorId == currentUserId) "You"
                                                    else author?.displayName ?: "Friend",
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = TimeFormatters.clockTime(checkIn.createdAt),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            AudienceBadge(AudienceType.fromKey(checkIn.audienceType))
                                            if (checkIn.authorId == currentUserId) {
                                                IconButton(onClick = { onDeleteCheckIn(checkIn.id) }) {
                                                    Icon(
                                                        Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Delete check-in",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(10.dp))
                                        when (status) {
                                            CheckInStatus.RESPONDED -> {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    if (!checkIn.emoji.isNullOrBlank()) {
                                                        Text(checkIn.emoji, fontSize = 24.sp)
                                                    }
                                                    if (!checkIn.text.isNullOrBlank()) {
                                                        Text(checkIn.text, style = MaterialTheme.typography.bodyMedium)
                                                    }
                                                }
                                                if (!checkIn.mediaId.isNullOrBlank()) {
                                                    Spacer(Modifier.height(10.dp))
                                                    RemoteMediaPhoto(
                                                        mediaId = checkIn.mediaId,
                                                        loadMedia = loadMedia,
                                                        contentDescription = "History check-in photo",
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                }
                                            }
                                            CheckInStatus.SKIPPED -> Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                ) {
                                                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Text("Skipped check-in", style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                            CheckInStatus.NOT_RESPONDED -> Surface(
                                                color = semantic.warningContainer,
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                ) {
                                                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = semantic.warning, modifier = Modifier.size(14.dp))
                                                    Text("Not responded", style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                                                }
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
}
