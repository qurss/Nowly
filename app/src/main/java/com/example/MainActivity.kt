package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.UiState
import com.example.data.local.SchedulePreferencesStore
import com.example.data.model.PendingPrompt
import com.example.data.repository.AuthHelper
import com.example.data.repository.MessagingRepository
import com.example.data.repository.NowlyRepository
import com.example.notifications.NotificationHelper
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatThreadScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.CheckInScreen
import com.example.ui.screens.CircleScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeNowScreen
import com.example.ui.screens.OnboardingProfileScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.theme.NowlyTheme
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.UserEvent
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class NowlyTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    NOW("Now", Icons.Rounded.RadioButtonChecked, Icons.Outlined.RadioButtonChecked, "nav_now"),
    HISTORY("History", Icons.Rounded.History, Icons.Outlined.History, "nav_history"),
    CHATS("Chats", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chats"),
    CIRCLE("Circle", Icons.Rounded.People, Icons.Outlined.PeopleOutline, "nav_circle"),
    PROFILE("Profile", Icons.Rounded.Person, Icons.Outlined.PersonOutline, "nav_profile"),
}

private data class LaunchTarget(
    val openCheckInPrompt: PendingPrompt? = null,
    val openConversationId: String? = null,
)

class MainActivity : ComponentActivity() {
    private var launchTargetState = mutableStateOf(LaunchTarget())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        handleIntent(intent)

        val prefsStore = SchedulePreferencesStore(applicationContext)

        setContent {
            val darkPref by prefsStore.darkModeFlow.collectAsStateWithLifecycle(initialValue = "system")
            NowlyTheme(darkModePreference = darkPref) {
                NowlyRoot(
                    launchTarget = launchTargetState.value,
                    onConsumeLaunchTarget = { launchTargetState.value = LaunchTarget() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_OPEN_CHECKIN, false)) {
            val pid = intent.getStringExtra(NotificationHelper.EXTRA_PROMPT_ID)
                ?: "p_${System.currentTimeMillis()}"
            val deadline = intent.getLongExtra(
                NotificationHelper.EXTRA_DEADLINE_MS,
                System.currentTimeMillis() + 20 * 60 * 1000L,
            )
            launchTargetState.value = LaunchTarget(
                openCheckInPrompt = PendingPrompt(pid, System.currentTimeMillis(), deadline),
            )
        } else {
            val cid = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_CHAT_ID)
            if (!cid.isNullOrBlank()) {
                launchTargetState.value = LaunchTarget(openConversationId = cid)
            }
        }
    }
}

@Composable
private fun NowlyRoot(
    launchTarget: LaunchTarget,
    onConsumeLaunchTarget: () -> Unit,
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedNowlyApp(
                currentUserId = user.uid,
                suggestedDisplayName = user.displayName ?: user.email?.substringBefore("@") ?: "Friend",
                launchTarget = launchTarget,
                onConsumeLaunchTarget = onConsumeLaunchTarget,
            )
        }
    }
}

@Composable
private fun AuthenticatedNowlyApp(
    currentUserId: String,
    suggestedDisplayName: String,
    launchTarget: LaunchTarget,
    onConsumeLaunchTarget: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val repo = NowlyRepository(db)
                val msgRepo = MessagingRepository(db, repo)
                val store = SchedulePreferencesStore(app)
                MainViewModel(
                    currentUserId = currentUserId,
                    repository = repo,
                    messagingRepository = msgRepo,
                    prefsStore = store,
                    appContext = app,
                )
            }
        },
    )

    val myProfileState by viewModel.myProfile.collectAsStateWithLifecycle()
    val mySettings by viewModel.mySettings.collectAsStateWithLifecycle()
    val socialGraph by viewModel.socialGraph.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val checkInsState by viewModel.checkIns.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversations.collectAsStateWithLifecycle()
    val searchResult by viewModel.searchResult.collectAsStateWithLifecycle()
    val pendingPrompt by viewModel.pendingPrompt.collectAsStateWithLifecycle()
    val nextScheduledAtMs by viewModel.nextScheduledAtMs.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(NowlyTab.NOW) }
    var activeCheckInPrompt by remember { mutableStateOf<PendingPrompt?>(null) }
    var showCheckInScreen by remember { mutableStateOf(false) }
    var activeConversationId by remember { mutableStateOf<String?>(null) }
    var hasNotifPermission by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPermission = granted
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(launchTarget) {
        if (launchTarget.openCheckInPrompt != null) {
            activeCheckInPrompt = launchTarget.openCheckInPrompt
            showCheckInScreen = true
            onConsumeLaunchTarget()
        } else if (launchTarget.openConversationId != null) {
            activeConversationId = launchTarget.openConversationId
            currentTab = NowlyTab.CHATS
            onConsumeLaunchTarget()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UserEvent.Toast -> snackbarHostState.showSnackbar(event.message)
                is UserEvent.OpenChat -> {
                    activeConversationId = event.conversationId
                    currentTab = NowlyTab.CHATS
                }
                is UserEvent.CheckInSubmitted -> {
                    showCheckInScreen = false
                    activeCheckInPrompt = null
                }
                is UserEvent.AccountDeleted -> {
                    AuthHelper.signOut(context)
                }
            }
        }
    }

    val doSignOut: () -> Unit = {
        scope.launch {
            AuthHelper.signOut(context)
        }
    }

    when (val pState = myProfileState) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(pState.message, color = MaterialTheme.colorScheme.error)
        }
        is UiState.Success -> {
            val myProfile = pState.data
            if (myProfile == null) {
                OnboardingProfileScreen(
                    suggestedName = suggestedDisplayName,
                    isBusy = isBusy,
                    onCreateProfile = { u, d, b, c, av -> viewModel.createProfile(u, d, b, c, av) },
                    onSignOut = doSignOut,
                )
            } else {
                val activeConversation = remember(activeConversationId, conversationsState) {
                    activeConversationId?.let { id ->
                        (conversationsState as? UiState.Success)?.data?.firstOrNull { it.id == id }
                    }
                }

                when {
                    showCheckInScreen -> CheckInScreen(
                        prompt = activeCheckInPrompt ?: pendingPrompt,
                        settings = mySettings,
                        socialGraph = socialGraph,
                        profiles = profiles,
                        isBusy = isBusy,
                        onSubmit = { pid, emoji, text, photo, aud, sel, pMs, dMs ->
                            viewModel.submitCheckIn(pid, emoji, text, photo, aud, sel, pMs, dMs)
                        },
                        onSkip = { pid, pMs, dMs -> viewModel.skipCheckIn(pid, pMs, dMs) },
                        onBack = { showCheckInScreen = false },
                    )

                    activeConversation != null -> ChatThreadScreen(
                        currentUserId = currentUserId,
                        conversation = activeConversation,
                        messagesFlow = remember(activeConversation.id) { viewModel.observeMessages(activeConversation.id) },
                        profiles = profiles,
                        socialGraph = socialGraph,
                        loadMedia = { viewModel.loadMediaItem(it) },
                        onSendMessage = { kind, text, mediaB64, dur ->
                            viewModel.sendMessage(activeConversation, kind, text, mediaB64, dur)
                        },
                        onMarkRead = { msgs -> viewModel.markConversationRead(activeConversation, msgs) },
                        onUpdateGroup = { t, members -> viewModel.updateGroupMembers(activeConversation, t, members) },
                        onLeaveGroup = { viewModel.leaveGroup(activeConversation) },
                        onBack = { activeConversationId = null },
                    )

                    else -> {
                        val unreadChatsCount = (conversationsState as? UiState.Success)?.data
                            ?.count { conv ->
                                currentUserId !in conv.readByUids &&
                                    conv.lastMessageSenderId != null &&
                                    conv.lastMessageSenderId != currentUserId
                            } ?: 0
                        val incomingReqCount = socialGraph.incomingRequests.size

                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val useRail = maxWidth >= 680.dp

                            Scaffold(
                                contentWindowInsets = WindowInsets.safeDrawing,
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                floatingActionButton = {
                                    if (currentTab == NowlyTab.NOW) {
                                        ExtendedFloatingActionButton(
                                            onClick = {
                                                activeCheckInPrompt = pendingPrompt
                                                showCheckInScreen = true
                                            },
                                            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                            text = { Text("Check in") },
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.testTag("fab_check_in"),
                                        )
                                    }
                                },
                                bottomBar = {
                                    if (!useRail) {
                                        NavigationBar(windowInsets = WindowInsets.navigationBars) {
                                            NowlyTab.entries.forEach { tab ->
                                                val selected = currentTab == tab
                                                val badgeCount = when (tab) {
                                                    NowlyTab.CHATS -> unreadChatsCount
                                                    NowlyTab.CIRCLE -> incomingReqCount
                                                    else -> 0
                                                }
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = { currentTab = tab },
                                                    icon = {
                                                        BadgedBox(
                                                            badge = {
                                                                if (badgeCount > 0) {
                                                                    Badge { Text("$badgeCount") }
                                                                }
                                                            }
                                                        ) {
                                                            Icon(
                                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                                contentDescription = tab.label,
                                                            )
                                                        }
                                                    },
                                                    label = { Text(tab.label) },
                                                    modifier = Modifier.testTag(tab.tag),
                                                )
                                            }
                                        }
                                    }
                                },
                            ) { innerPadding ->
                                Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                                    if (useRail) {
                                        NavigationRail(
                                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                                        ) {
                                            NowlyTab.entries.forEach { tab ->
                                                val selected = currentTab == tab
                                                NavigationRailItem(
                                                    selected = selected,
                                                    onClick = { currentTab = tab },
                                                    icon = {
                                                        Icon(
                                                            if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                            contentDescription = tab.label,
                                                        )
                                                    },
                                                    label = { Text(tab.label) },
                                                )
                                            }
                                        }
                                    }

                                    Crossfade(
                                        targetState = currentTab,
                                        label = "tab_crossfade",
                                        modifier = Modifier.weight(1f),
                                    ) { tab ->
                                        when (tab) {
                                            NowlyTab.NOW -> HomeNowScreen(
                                                currentUserId = currentUserId,
                                                myProfile = myProfile,
                                                checkInsState = checkInsState,
                                                profiles = profiles,
                                                socialGraph = socialGraph,
                                                pendingPrompt = pendingPrompt,
                                                nextScheduledAtMs = nextScheduledAtMs,
                                                loadMedia = { viewModel.loadMediaItem(it) },
                                                onOpenCheckIn = { prompt ->
                                                    activeCheckInPrompt = prompt
                                                    showCheckInScreen = true
                                                },
                                                onOpenChat = { viewModel.startDirectChat(it) },
                                                onOpenCircle = { currentTab = NowlyTab.CIRCLE },
                                                onBlockUser = { viewModel.blockUser(it) },
                                                onReportUser = { uid, r, d, cid -> viewModel.reportUser(uid, r, d, cid) },
                                                onMarkPromptMissed = { viewModel.markPromptMissed(it) },
                                            )
                                            NowlyTab.HISTORY -> HistoryScreen(
                                                currentUserId = currentUserId,
                                                checkInsState = checkInsState,
                                                profiles = profiles,
                                                socialGraph = socialGraph,
                                                loadMedia = { viewModel.loadMediaItem(it) },
                                                onDeleteCheckIn = { viewModel.deleteCheckIn(it) },
                                            )
                                            NowlyTab.CHATS -> ChatsScreen(
                                                currentUserId = currentUserId,
                                                conversationsState = conversationsState,
                                                profiles = profiles,
                                                socialGraph = socialGraph,
                                                onOpenConversation = { activeConversationId = it.id },
                                                onCreateGroup = { title, members -> viewModel.createGroupChat(title, members) },
                                                onOpenCircle = { currentTab = NowlyTab.CIRCLE },
                                            )
                                            NowlyTab.CIRCLE -> CircleScreen(
                                                currentUserId = currentUserId,
                                                socialGraph = socialGraph,
                                                profiles = profiles,
                                                searchResult = searchResult,
                                                onSearchUsername = { viewModel.searchByUsername(it) },
                                                onClearSearch = { viewModel.clearSearch() },
                                                onFollow = { viewModel.followUser(it) },
                                                onUnfollow = { viewModel.unfollowUser(it) },
                                                onSendFriendRequest = { viewModel.sendFriendRequest(it) },
                                                onRespondRequest = { req, accept -> viewModel.respondToFriendRequest(req, accept) },
                                                onCancelRequest = { req -> viewModel.cancelFriendRequest(req) },
                                                onRemoveFriend = { viewModel.removeFriend(it) },
                                                onBlockUser = { viewModel.blockUser(it) },
                                                onReportUser = { uid, r, d -> viewModel.reportUser(uid, r, d) },
                                                onOpenChat = { viewModel.startDirectChat(it) },
                                            )
                                            NowlyTab.PROFILE -> ProfileSettingsScreen(
                                                myProfile = myProfile,
                                                settings = mySettings,
                                                socialGraph = socialGraph,
                                                profiles = profiles,
                                                nextScheduledAtMs = nextScheduledAtMs,
                                                hasNotificationPermission = hasNotifPermission,
                                                onRequestNotificationPermission = {
                                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                    }
                                                },
                                                onUpdateProfile = { d, b, p, c, av -> viewModel.updateProfile(d, b, p, c, av) },
                                                onSaveSettings = { viewModel.saveSettings(it) },
                                                onSetDarkMode = { viewModel.setDarkMode(it) },
                                                onTriggerTestPrompt = { viewModel.triggerTestPrompt() },
                                                onUnblockUser = { viewModel.unblockUser(it) },
                                                onSignOut = doSignOut,
                                                onDeleteAccount = { viewModel.deleteAccount(myProfile.username) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
