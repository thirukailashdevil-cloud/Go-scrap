package com.zovial.goscrap

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.core.theme.GoScrapTheme
import com.zovial.goscrap.ui.auth.AuthViewModel
import com.zovial.goscrap.ui.auth.LoginScreen
import com.zovial.goscrap.ui.auth.OnboardingScreen
import com.zovial.goscrap.ui.auth.RegisterScreen
import com.zovial.goscrap.ui.auth.SplashScreen
import com.zovial.goscrap.ui.chat.ChatDetailScreen
import com.zovial.goscrap.ui.chat.ChatInboxScreen
import com.zovial.goscrap.ui.chat.ChatViewModel
import com.zovial.goscrap.ui.home.HomeScreen
import com.zovial.goscrap.ui.materials.MaterialsScreen
import com.zovial.goscrap.ui.navigation.MainScaffold
import com.zovial.goscrap.ui.navigation.Routes
import com.zovial.goscrap.ui.pickups.PickupViewModel
import com.zovial.goscrap.ui.pickups.PickupsScreen
import com.zovial.goscrap.ui.profile.*

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(GoScrapColors.Carbon.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(GoScrapColors.Carbon.toArgb()),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val container = (application as GoScrapApp).container

        setContent {
            val authViewModel = remember { AuthViewModel(container) }
            val pickupViewModel = remember { PickupViewModel(container) }
            val chatViewModel = remember { ChatViewModel(container) }
            val profileViewModel = remember { ProfileViewModel(container) }

            val session by authViewModel.session.collectAsStateWithLifecycle()
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            val isOnline by container.networkMonitor.isOnline.collectAsStateWithLifecycle()
            val pickups by pickupViewModel.pickups.collectAsStateWithLifecycle()
            val pickupUiState by pickupViewModel.uiState.collectAsStateWithLifecycle()
            val conversations by chatViewModel.conversations.collectAsStateWithLifecycle()
            val unreadChats by chatViewModel.totalUnread.collectAsStateWithLifecycle()
            val chatUiState by chatViewModel.uiState.collectAsStateWithLifecycle()
            val isSseConnected by chatViewModel.isSseConnected.collectAsStateWithLifecycle()
            val notifications by profileViewModel.notifications.collectAsStateWithLifecycle()
            val unreadNotifications by profileViewModel.unreadNotifications.collectAsStateWithLifecycle()
            val profileUiState by profileViewModel.uiState.collectAsStateWithLifecycle()

            var selectedMaterialCode by remember { mutableStateOf<String?>(null) }
            var preselectedPickupMaterial by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(session.isLoggedIn) {
                if (session.isLoggedIn) {
                    chatViewModel.startRealtime()
                    pickupViewModel.refresh()
                    profileViewModel.refreshProfile()
                    profileViewModel.refreshNotifications()
                } else {
                    chatViewModel.stopRealtime()
                }
            }

            LaunchedEffect(isOnline, session.isLoggedIn) {
                if (isOnline && session.isLoggedIn) {
                    container.chatRepository.syncPendingMessages()
                    container.pickupRepository.syncPendingPickups()
                }
            }

            GoScrapTheme(darkTheme = session.darkTheme) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route

                val bottomNavRoutes = setOf(
                    Routes.HOME,
                    Routes.MATERIALS,
                    Routes.PICKUP,
                    Routes.CHAT,
                    Routes.PROFILE,
                )

                val navigateTab: (String) -> Unit = { target ->
                    navController.navigate(target) {
                        popUpTo(Routes.HOME) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                val contentNav: @Composable () -> Unit = {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.SPLASH,
                    ) {
                        composable(Routes.SPLASH) {
                            SplashScreen(
                                backendStatus = authState.backendStatus,
                                onFinished = {
                                    val target = when {
                                        session.isLoggedIn -> Routes.HOME
                                        !session.onboardingCompleted -> Routes.ONBOARDING
                                        else -> Routes.LOGIN
                                    }
                                    navController.navigate(target) {
                                        popUpTo(Routes.SPLASH) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable(Routes.ONBOARDING) {
                            OnboardingScreen(
                                onComplete = {
                                    authViewModel.completeOnboarding()
                                    navController.navigate(Routes.LOGIN) {
                                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable(Routes.LOGIN) {
                            LoginScreen(
                                state = authState,
                                onLogin = { email, pass ->
                                    authViewModel.login(email, pass) {
                                        navController.navigate(Routes.HOME) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onForgotPassword = { authViewModel.requestPasswordReset(it) },
                                onNavigateRegister = {
                                    authViewModel.clearMessages()
                                    navController.navigate(Routes.REGISTER)
                                },
                                onClearMessages = { authViewModel.clearMessages() },
                            )
                        }

                        composable(Routes.REGISTER) {
                            RegisterScreen(
                                state = authState,
                                onRegister = { name, email, phone, city, pass, confirm ->
                                    authViewModel.register(name, email, phone, city, pass, confirm) {
                                        navController.navigate(Routes.HOME) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onBackToLogin = { navController.popBackStack() },
                                onClearMessages = { authViewModel.clearMessages() },
                            )
                        }

                        composable(Routes.HOME) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                            ) {
                                HomeScreen(
                                    session = session,
                                    isOnline = isOnline,
                                    recentPickups = pickups,
                                    unreadNotifications = unreadNotifications,
                                    unreadChats = unreadChats,
                                    onRequestPickup = { navigateTab(Routes.PICKUP) },
                                    onSelectMaterial = { mat ->
                                        selectedMaterialCode = mat.code
                                        navigateTab(Routes.MATERIALS)
                                    },
                                    onOpenMaterials = { navigateTab(Routes.MATERIALS) },
                                    onOpenChat = { navigateTab(Routes.CHAT) },
                                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                                    onOpenProfile = { navigateTab(Routes.PROFILE) },
                                    onOpenSupport = { navController.navigate(Routes.SUPPORT) },
                                )
                            }
                        }

                        composable(Routes.MATERIALS) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                            ) {
                                MaterialsScreen(
                                    initialSelectedCode = selectedMaterialCode,
                                    onScheduleWithMaterial = { mat ->
                                        preselectedPickupMaterial = mat.name
                                        navigateTab(Routes.PICKUP)
                                    },
                                )
                            }
                        }

                        composable(Routes.PICKUP) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                            ) {
                                PickupsScreen(
                                    session = session,
                                    pickups = pickups,
                                    uiState = pickupUiState,
                                    preselectedMaterial = preselectedPickupMaterial,
                                    onConsumePreselectedMaterial = { preselectedPickupMaterial = null },
                                    onSubmit = { mats, addr, city, phone, date, win, notes, photo ->
                                        pickupViewModel.submitPickup(
                                            mats, addr, city, phone, date, win, notes, photo,
                                            onSuccess = {},
                                        )
                                    },
                                    onRefresh = { pickupViewModel.refresh() },
                                    onCancelPickup = { pickupViewModel.cancelPickup(it) },
                                    onClearMessages = { pickupViewModel.clearMessages() },
                                )
                            }
                        }

                        composable(Routes.CHAT) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                            ) {
                                ChatInboxScreen(
                                    conversations = conversations,
                                    uiState = chatUiState,
                                    isSseConnected = isSseConnected,
                                    onRefresh = { chatViewModel.refreshConversations() },
                                    onSearchMembers = { chatViewModel.searchMembers(it) },
                                    onOpenConversation = { id -> navController.navigate(Routes.chatDetail(id)) },
                                    onStartChatWithUser = { peerId ->
                                        chatViewModel.openConversationWithUser(peerId) { convId ->
                                            navController.navigate(Routes.chatDetail(convId))
                                        }
                                    },
                                )
                            }
                        }

                        composable(
                            route = Routes.CHAT_DETAIL,
                            arguments = listOf(navArgument("conversationId") { type = NavType.StringType }),
                        ) { entry ->
                            val conversationId = entry.arguments?.getString("conversationId").orEmpty()
                            val conversation by chatViewModel.observeConversation(conversationId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            val messages by chatViewModel.observeMessages(conversationId)
                                .collectAsStateWithLifecycle(initialValue = emptyList())

                            LaunchedEffect(conversation?.id) {
                                conversation?.let { chatViewModel.loadInitialMessages(it) }
                            }

                            ChatDetailScreen(
                                myUserId = session.userId,
                                conversation = conversation,
                                messages = messages,
                                uiState = chatUiState,
                                onBack = { navController.popBackStack() },
                                onLoadMore = { chatViewModel.loadMoreMessages(conversationId) },
                                onSend = { body, attachment, replyTo ->
                                    chatViewModel.sendMessage(conversationId, body, attachment, replyTo)
                                },
                                onRetry = { chatViewModel.retryMessage(it) },
                                onTyping = { conversation?.let { chatViewModel.onTyping(it) } },
                                onMarkMessageRead = { msg -> chatViewModel.markIncomingMessageRead(msg, session.userId) },
                                onToggleBlock = { peerId -> chatViewModel.toggleBlock(peerId) },
                                onReport = { peerId, reason, details ->
                                    chatViewModel.reportUser(peerId, conversationId, reason, details)
                                },
                                onClearMessages = { chatViewModel.clearMessages() },
                            )
                        }

                        composable(Routes.PROFILE) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                            ) {
                                ProfileScreen(
                                    session = session,
                                    uiState = profileUiState,
                                    unreadNotifications = unreadNotifications,
                                    onUpdateProfile = { name, phone, address, city ->
                                        profileViewModel.updateProfile(name, phone, address, city)
                                    },
                                    onUploadAvatar = { profileViewModel.uploadAvatar(it) },
                                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                    onOpenSupport = { navController.navigate(Routes.SUPPORT) },
                                    onLogout = {
                                        profileViewModel.logout {
                                            navController.navigate(Routes.LOGIN) {
                                                popUpTo(0) { inclusive = true }
                                            }
                                        }
                                    },
                                    onClearMessages = { profileViewModel.clearMessages() },
                                )
                            }
                        }

                        composable(Routes.NOTIFICATIONS) {
                            NotificationsScreen(
                                notifications = notifications,
                                onBack = { navController.popBackStack() },
                                onRefresh = { profileViewModel.refreshNotifications() },
                                onMarkRead = { profileViewModel.markNotificationRead(it) },
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                session = session,
                                onBack = { navController.popBackStack() },
                                onToggleDarkTheme = { profileViewModel.setDarkTheme(it) },
                                onToggleNotifications = { profileViewModel.setNotificationsEnabled(it) },
                            )
                        }

                        composable(Routes.SUPPORT) {
                            SupportScreen(
                                uiState = profileUiState,
                                onBack = { navController.popBackStack() },
                                onLoadTickets = { profileViewModel.loadSupportTickets() },
                                onSubmitTicket = { subj, cat, msg ->
                                    profileViewModel.submitSupportTicket(subj, cat, msg)
                                },
                            )
                        }
                    }
                }

                MainScaffold(
                    showBottomBar = currentRoute in bottomNavRoutes,
                    currentRoute = currentRoute,
                    unreadChats = unreadChats,
                    onNavigateTab = navigateTab,
                ) {
                    contentNav()
                }
            }
        }
    }
}
