package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.core.MediaUtils
import com.example.core.TimeFormatters
import com.example.data.model.AudienceType
import com.example.data.model.DarkModePreference
import com.example.data.model.NotificationSoundPreset
import com.example.data.model.PrivateUserSettings
import com.example.data.model.UserProfile
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.parseHexColor
import com.example.ui.theme.AvatarPaletteHexes
import com.example.ui.viewmodel.SocialGraphState
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsScreen(
    myProfile: UserProfile?,
    settings: PrivateUserSettings,
    socialGraph: SocialGraphState,
    profiles: Map<String, UserProfile>,
    nextScheduledAtMs: Long,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onUpdateProfile: (displayName: String, bio: String, privateAccount: Boolean, colorHex: String, avatarBase64: String?) -> Unit,
    onSaveSettings: (PrivateUserSettings) -> Unit,
    onSetDarkMode: (String) -> Unit,
    onTriggerTestPrompt: () -> Unit,
    onUnblockUser: (String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showEditProfile by remember { mutableStateOf(false) }
    var showBlockedDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showAddTimeDialog by remember { mutableStateOf(false) }

    val dayLabels = listOf(1L to "M", 2L to "T", 3L to "W", 4L to "T", 5L to "F", 6L to "S", 7L to "S")

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "ACCOUNT & RHYTHM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(2.dp))
                Text("Profile", style = MaterialTheme.typography.headlineLarge)
            }
        }

        // Profile hero card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(profile = myProfile, size = 66.dp, borderColor = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(myProfile?.displayName ?: "You", style = MaterialTheme.typography.titleLarge)
                            Text(
                                myProfile?.let { "@${it.username}" } ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!myProfile?.bio.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(myProfile.bio, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        OutlinedButton(onClick = { showEditProfile = true }, modifier = Modifier.testTag("edit_profile_button")) {
                            Text("Edit")
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        StatChip("Friends", socialGraph.friendUids.size)
                        StatChip("Mutuals", socialGraph.mutualUids.size)
                        StatChip("Followers", socialGraph.followerUids.size)
                        StatChip("Following", socialGraph.followingUids.size)
                    }
                }
            }
        }

        // Notification permission banner if missing
        if (!hasNotificationPermission) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Enable notifications to receive spontaneous check-in prompts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = onRequestNotificationPermission) {
                            Text("Enable")
                        }
                    }
                }
            }
        }

        // Scheduling Studio
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Check-in schedule", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                if (nextScheduledAtMs > System.currentTimeMillis())
                                    "Next prompt in ${TimeFormatters.formatRemaining(nextScheduledAtMs)}"
                                else "Dual random & scheduled reminders",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        OutlinedButton(onClick = onTriggerTestPrompt, modifier = Modifier.testTag("test_prompt_button")) {
                            Text("Send now")
                        }
                    }

                    // Random spontaneous check-ins
                    ToggleRow(
                        title = "Random spontaneous prompts",
                        subtitle = "${settings.randomPerDay} per day during active hours",
                        checked = settings.randomCheckInsEnabled,
                        onCheckedChange = { onSaveSettings(settings.copy(randomCheckInsEnabled = it)) },
                    )
                    if (settings.randomCheckInsEnabled) {
                        Slider(
                            value = settings.randomPerDay.toFloat(),
                            onValueChange = { onSaveSettings(settings.copy(randomPerDay = it.toLong().coerceIn(1L, 10L))) },
                            valueRange = 1f..10f,
                            steps = 8,
                        )
                    }

                    // Fixed interval
                    ToggleRow(
                        title = "Fixed interval reminders",
                        subtitle = "Every ${settings.intervalMinutes / 60}h ${settings.intervalMinutes % 60}m",
                        checked = settings.fixedIntervalEnabled,
                        onCheckedChange = { onSaveSettings(settings.copy(fixedIntervalEnabled = it)) },
                    )
                    if (settings.fixedIntervalEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(60L to "1h", 120L to "2h", 180L to "3h", 240L to "4h").forEach { (mins, label) ->
                                FilterChip(
                                    selected = settings.intervalMinutes == mins,
                                    onClick = { onSaveSettings(settings.copy(intervalMinutes = mins)) },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }

                    // Active days
                    Text("Active days", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        dayLabels.forEach { (dayNum, letter) ->
                            val selected = dayNum in settings.activeDays
                            Surface(
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val updated = if (selected) settings.activeDays - dayNum else settings.activeDays + dayNum
                                        if (updated.isNotEmpty()) onSaveSettings(settings.copy(activeDays = updated.sorted()))
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        letter,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // Custom scheduled times
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Custom times", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { showAddTimeDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add time")
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        settings.customTimesMinutes.sorted().forEach { mins ->
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                                ) {
                                    Text(
                                        TimeFormatters.formatMinutesOfDay(mins.toInt()),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                    IconButton(
                                        onClick = {
                                            onSaveSettings(settings.copy(customTimesMinutes = settings.customTimesMinutes - mins))
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove time", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Active hours & Quiet hours
                    Text(
                        "Active window: ${TimeFormatters.formatMinutesOfDay(settings.activeStartMinutes.toInt())} – ${TimeFormatters.formatMinutesOfDay(settings.activeEndMinutes.toInt())}",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            (480L to 1200L) to "08:00–20:00",
                            (540L to 1260L) to "09:00–21:00",
                            (600L to 1320L) to "10:00–22:00",
                        ).forEach { (range, label) ->
                            FilterChip(
                                selected = settings.activeStartMinutes == range.first && settings.activeEndMinutes == range.second,
                                onClick = {
                                    onSaveSettings(settings.copy(activeStartMinutes = range.first, activeEndMinutes = range.second))
                                },
                                label = { Text(label) },
                            )
                        }
                    }

                    ToggleRow(
                        title = "Quiet hours",
                        subtitle = "Disabled ${TimeFormatters.formatMinutesOfDay(settings.quietStartMinutes.toInt())} – ${TimeFormatters.formatMinutesOfDay(settings.quietEndMinutes.toInt())}",
                        checked = settings.quietHoursEnabled,
                        onCheckedChange = { onSaveSettings(settings.copy(quietHoursEnabled = it)) },
                    )

                    // Sound & Vibration
                    Text("Notification sound", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotificationSoundPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.notificationSound == preset.key,
                                onClick = { onSaveSettings(settings.copy(notificationSound = preset.key)) },
                                label = { Text(preset.label) },
                            )
                        }
                    }

                    ToggleRow(
                        title = "Vibration",
                        subtitle = "Vibrate on spontaneous check-in prompts",
                        checked = settings.vibrationEnabled,
                        onCheckedChange = { onSaveSettings(settings.copy(vibrationEnabled = it)) },
                    )
                }
            }
        }

        // Privacy & Appearance
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Privacy & appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    ToggleRow(
                        title = "Private account",
                        subtitle = "Default visibility stays restricted to mutual followers",
                        checked = myProfile?.privateAccount ?: false,
                        onCheckedChange = { isPriv ->
                            if (myProfile != null) {
                                onUpdateProfile(myProfile.displayName, myProfile.bio, isPriv, myProfile.avatarColorHex, null)
                            }
                        },
                    )

                    Text("Default check-in audience", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudienceType.entries.forEach { aud ->
                            FilterChip(
                                selected = settings.defaultAudience == aud.key,
                                onClick = { onSaveSettings(settings.copy(defaultAudience = aud.key)) },
                                label = { Text(aud.label) },
                            )
                        }
                    }

                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DarkModePreference.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.darkModePreference == mode.key,
                                onClick = { onSetDarkMode(mode.key) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_${mode.key}"),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showBlockedDialog = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Blocked users (${socialGraph.blockedByMeUids.size})")
                    }
                }
            }
        }

        // Account Actions (Free v1 transparency + sign out + deletion)
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Nowly is 100% free with no ads or locked features.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sign out")
                    }
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.fillMaxWidth().testTag("delete_account_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete account", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showEditProfile && myProfile != null) {
        var name by remember { mutableStateOf(myProfile.displayName) }
        var bio by remember { mutableStateOf(myProfile.bio) }
        var color by remember { mutableStateOf(myProfile.avatarColorHex) }
        var avatarB64 by remember { mutableStateOf(myProfile.avatarBase64) }

        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                scope.launch {
                    MediaUtils.compressAvatarToBase64(context, uri).onSuccess { avatarB64 = it }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { showEditProfile = false },
            title = { Text("Edit profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Change profile photo")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AvatarPaletteHexes.take(6).forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(hex))
                                    .then(
                                        if (hex == color) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { color = hex },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 50) name = it },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { if (it.length <= 160) bio = it },
                        label = { Text("Bio") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateProfile(name, bio, myProfile.privateAccount, color, avatarB64)
                    showEditProfile = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditProfile = false }) { Text("Cancel") } },
        )
    }

    if (showBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            title = { Text("Blocked users") },
            text = {
                if (socialGraph.blockedByMeUids.isEmpty()) {
                    Text("You haven't blocked anyone.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        socialGraph.blockedByMeUids.forEach { uid ->
                            val p = profiles[uid]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(p?.displayName ?: uid.take(10), modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = { onUnblockUser(uid) }) { Text("Unblock") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBlockedDialog = false }) { Text("Done") } },
        )
    }

    if (showAddTimeDialog) {
        val presets = listOf(480L, 540L, 600L, 660L, 720L, 780L, 840L, 900L, 960L, 1020L, 1080L, 1140L, 1200L, 1260L)
        AlertDialog(
            onDismissRequest = { showAddTimeDialog = false },
            title = { Text("Add a scheduled time") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { mins ->
                        FilterChip(
                            selected = mins in settings.customTimesMinutes,
                            onClick = {
                                val next = (settings.customTimesMinutes + mins).distinct().sorted().take(12)
                                onSaveSettings(settings.copy(customTimesMinutes = next))
                                showAddTimeDialog = false
                            },
                            label = { Text(TimeFormatters.formatMinutesOfDay(mins.toInt())) },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddTimeDialog = false }) { Text("Close") } },
        )
    }

    if (showDeleteConfirm) {
        ConfirmActionDialog(
            title = "Delete your Nowly account?",
            body = "This removes your profile, @username reservation, private settings, and authentication account.",
            confirmLabel = "Delete permanently",
            isDestructive = true,
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDeleteAccount()
            },
        )
    }
}

@Composable
private fun StatChip(label: String, count: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$count", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
