package com.zovial.goscrap

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.google.firebase.messaging.FirebaseMessaging
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.core.theme.GoScrapTheme
import com.zovial.goscrap.core.util.AppUpdateManager
import com.zovial.goscrap.core.util.AppUpdateState
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.notifications.GoScrapFirebaseMessagingService
import com.zovial.goscrap.ui.admin.AdminDashboardScreen
import com.zovial.goscrap.ui.admin.AdminManageScreen
import com.zovial.goscrap.ui.admin.AdminPickupsScreen
import com.zovial.goscrap.ui.admin.AdminViewModel
import com.zovial.goscrap.ui.agent.AgentJobsScreen
import com.zovial.goscrap.ui.agent.AgentViewModel
import com.zovial.goscrap.ui.auth.AdminAuthScreen
import com.zovial.goscrap.ui.auth.AuthViewModel
import com.zovial.goscrap.ui.auth.LoginScreen
import com.zovial.goscrap.ui.auth.OnboardingScreen
import com.zovial.goscrap.ui.auth.RegisterScreen
import com.zovial.goscrap.ui.auth.SplashScreen
import com.zovial.goscrap.ui.chat.ChatDetailScreen
import com.zovial.goscrap.ui.chat.ChatInboxScreen
import com.zovial.goscrap.ui.chat.ChatViewModel
import com.zovial.goscrap.ui.chat.NewChatScreen
import com.zovial.goscrap.ui.components.AppUpdateDialog
import com.zovial.goscrap.ui.home.HomeScreen
import com.zovial.goscrap.ui.materials.MaterialsScreen
import com.zovial.goscrap.ui.navigation.MainScaffold
import com.zovial.goscrap.ui.navigation.Routes
import com.zovial.goscrap.ui.pickups.PickupViewModel
import com.zovial.goscrap.ui.pickups.PickupsScreen
import com.zovial.goscrap.ui.profile.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private var deepLinkConversationId by mutableStateOf<String?>(null)
    private var deepLinkOpenChatInbox by mutableStateOf(false)
    private var deepLinkAgentRequestId by mutableStateOf<String?>(null)
    private var pendingSharedText by mutableStateOf<String?>(null)
    private var pendingSharedUri by mutableStateOf<android.net.Uri?>(null)

    private fun handleDeepLinkIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
            val sharedStream: android.net.Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (!sharedText.isNullOrBlank() || sharedStream != null) {
                pendingSharedText = sharedText
                pendingSharedUri = sharedStream
                deepLinkOpenChatInbox = true
            }
            return
        }
        val dataUri = intent?.data
        if (dataUri != null && dataUri.scheme == "goscrap" && dataUri.host == "chat") {
            val convSegment = dataUri.pathSegments?.firstOrNull()?.takeIf { it.isNotBlank() }
            if (convSegment != null) {
                deepLinkConversationId = convSegment
            } else {
                deepLinkOpenChatInbox = true
            }
        }
        intent?.getStringExtra(GoScrapFirebaseMessagingService.EXTRA_CONVERSATION_ID)
            ?.takeIf { it.isNotBlank() }
            ?.let { deepLinkConversationId = it }
        val notifType = intent?.getStringExtra(GoScrapFirebaseMessagingService.EXTRA_NOTIFICATION_TYPE)
            ?: intent?.getStringExtra("type")
        if (notifType == "CHAT_INBOX" && deepLinkConversationId.isNullOrBlank()) {
            deepLinkOpenChatInbox = true
        }
        val reqId = intent?.getStringExtra(GoScrapFirebaseMessagingService.EXTRA_AGENT_REQUEST_ID)
            ?: intent?.getStringExtra("requestId")
        if ((notifType == "AGENT_REGISTRATION_REQUEST" || !reqId.isNullOrBlank()) && !reqId.isNullOrBlank()) {
            deepLinkAgentRequestId = reqId
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        handleDeepLinkIntent(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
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
            val agentViewModel = remember { AgentViewModel(container) }
            val adminViewModel = remember { AdminViewModel(container) }
            val chatViewModel = remember { ChatViewModel(container) }
            val profileViewModel = remember { ProfileViewModel(container) }

            val session by authViewModel.session.collectAsStateWithLifecycle()
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            val isOnline by container.networkMonitor.isOnline.collectAsStateWithLifecycle()
            val pickupUiState by pickupViewModel.uiState.collectAsStateWithLifecycle()
            val agentUiState by agentViewModel.uiState.collectAsStateWithLifecycle()
            val adminUiState by adminViewModel.uiState.collectAsStateWithLifecycle()
            val conversations by chatViewModel.conversations.collectAsStateWithLifecycle()
            val unreadChats by chatViewModel.totalUnread.collectAsStateWithLifecycle()
            val chatUiState by chatViewModel.uiState.collectAsStateWithLifecycle()
            val isSocketConnected by chatViewModel.isSseConnected.collectAsStateWithLifecycle()
            val notifications by profileViewModel.notifications.collectAsStateWithLifecycle()
            val unreadNotifications by profileViewModel.unreadNotifications.collectAsStateWithLifecycle()
            val profileUiState by profileViewModel.uiState.collectAsStateWithLifecycle()

            var selectedMaterialCode by remember { mutableStateOf<String?>(null) }
            var preselectedPickupMaterial by remember { mutableStateOf<String?>(null) }

            val coroutineScope = rememberCoroutineScope()
            var updateState by remember { mutableStateOf<AppUpdateState>(AppUpdateState.Idle) }
            val lifecycleOwner = LocalLifecycleOwner.current

            LaunchedEffect(Unit) {
                val remote = AppUpdateManager.checkForUpdate(container.api)
                if (remote != null) {
                    updateState = AppUpdateState.Available(remote)
                }
            }

            DisposableEffect(lifecycleOwner, updateState) {
                val observer = LifecycleEventObserver { _, event ->
                    val current = updateState
                    if (event == Lifecycle.Event.ON_RESUME &&
                        current is AppUpdateState.NeedsInstallPermission &&
                        AppUpdateManager.canInstallPackages(this@MainActivity)
                    ) {
                        updateState = AppUpdateState.ReadyToInstall(current.info, current.apkFile)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val startUpdateDownload: (com.zovial.goscrap.data.remote.dto.AppVersionResponseDto) -> Unit = { info ->
                updateState = AppUpdateState.Downloading(info, 0f)
                coroutineScope.launch {
                    AppUpdateManager.downloadApk(this@MainActivity, info) { progress ->
                        updateState = AppUpdateState.Downloading(info, progress)
                    }.onSuccess { apkFile ->
                        if (AppUpdateManager.canInstallPackages(this@MainActivity)) {
                            updateState = AppUpdateState.ReadyToInstall(info, apkFile)
                            AppUpdateManager.launchInstaller(this@MainActivity, apkFile)
                        } else {
                            updateState = AppUpdateState.NeedsInstallPermission(info, apkFile)
                        }
                    }.onFailure { err ->
                        updateState = AppUpdateState.Failed(
                            info = info,
                            message = err.message ?: "Unable to download the update.",
                        )
                    }
                }
            }

            LaunchedEffect(session.isLoggedIn, session.userId, session.role) {
                if (session.isLoggedIn) {
                    chatViewModel.startRealtime()
                    profileViewModel.refreshProfile()
                    profileViewModel.refreshNotifications()
                    runCatching {
                        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                            if (!token.isNullOrBlank()) {
                                coroutineScope.launch {
                                    container.authRepository.updateFcmToken(token)
                                }
                            }
                        }
                    }
                    when (session.role) {
                        UserRole.CUSTOMER -> pickupViewModel.refresh()
                        UserRole.PICKUP_AGENT -> agentViewModel.refresh()
                        UserRole.ADMIN -> adminViewModel.refreshAll()
                    }
                } else {
                    chatViewModel.stopRealtime()
                }
            }

            LaunchedEffect(session.isLoggedIn, session.role) {
                if (session.isLoggedIn && session.role == UserRole.ADMIN) {
                    container.socketClient.agentRequestEvents.collect {
                        adminViewModel.refreshAll()
                    }
                }
            }

            LaunchedEffect(isOnline, session.isLoggedIn) {
                if (isOnline && session.isLoggedIn) {
                    container.chatRepository.syncPendingMessages()
                }
            }

            LaunchedEffect(session.darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (session.darkTheme) {
                        SystemBarStyle.dark(GoScrapColors.Carbon.toArgb())
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                    navigationBarStyle = if (session.darkTheme) {
                        SystemBarStyle.dark(GoScrapColors.Carbon.toArgb())
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                )
            }

            GoScrapTheme(darkTheme = session.darkTheme) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route

                LaunchedEffect(deepLinkConversationId, deepLinkOpenChatInbox, deepLinkAgentRequestId, session.isLoggedIn, session.role, currentRoute) {
                    val targetConv = deepLinkConversationId
                    if (!targetConv.isNullOrBlank() && session.isLoggedIn && currentRoute != Routes.SPLASH) {
                        deepLinkConversationId = null
                        navController.navigate(Routes.chatDetail(targetConv)) {
                            launchSingleTop = true
                        }
                    } else if (deepLinkOpenChatInbox && session.isLoggedIn && currentRoute != Routes.SPLASH) {
                        deepLinkOpenChatInbox = false
                        navController.navigate(Routes.CHAT) {
                            launchSingleTop = true
                        }
                    }
                    val targetReq = deepLinkAgentRequestId
                    if (!targetReq.isNullOrBlank() && session.isLoggedIn && session.role == UserRole.ADMIN && currentRoute != Routes.SPLASH) {
                        deepLinkAgentRequestId = null
                        adminViewModel.openAgentRequestById(targetReq)
                        navController.navigate(Routes.ADMIN_MANAGE) {
                            launchSingleTop = true
                        }
                    }
                }

                LaunchedEffect(currentRoute) {
                    if (currentRoute in setOf(Routes.LOGIN, Routes.REGISTER, Routes.REGISTER_CUSTOMER, Routes.REGISTER_AGENT, Routes.ADMIN_AUTH)) {
                        authViewModel.clearError()
                        authViewModel.verifyBackend()
                    }
                }

                val homeForRole: (UserRole) -> String = { role ->
                    when (role) {
                        UserRole.CUSTOMER -> Routes.HOME
                        UserRole.PICKUP_AGENT -> Routes.AGENT_JOBS
                        UserRole.ADMIN -> Routes.ADMIN_DASHBOARD
                    }
                }

                val bottomNavRoutes = setOf(
                    Routes.HOME,
                    Routes.MATERIALS,
                    Routes.PICKUP,
                    Routes.AGENT_JOBS,
                    Routes.ADMIN_DASHBOARD,
                    Routes.ADMIN_PICKUPS,
                    Routes.ADMIN_MANAGE,
                    Routes.CHAT,
                    Routes.PROFILE,
                )

                val navigateTab: (String) -> Unit = { target ->
                    val rootTab = homeForRole(session.role)
                    navController.navigate(target) {
                        popUpTo(rootTab) { saveState = true }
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
                                onFinished = {
                                    val target = when {
                                        session.isLoggedIn -> homeForRole(session.role)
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
                                onSendLoginOtp = { email -> authViewModel.sendLoginOtp(email) },
                                onVerifyLoginOtp = { email, otp ->
                                    authViewModel.verifyLoginOtp(email, otp) { role ->
                                        navController.navigate(homeForRole(role)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onChangeLoginEmail = { authViewModel.changeLoginEmail() },
                                onLoginWithPassword = { email, pass ->
                                    authViewModel.login(email, pass) { role ->
                                        navController.navigate(homeForRole(role)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onSendForgotPasswordCode = { email -> authViewModel.sendForgotPasswordCode(email) },
                                onResetPassword = { email, code, newPass, confirmPass ->
                                    authViewModel.submitPasswordReset(email, code, newPass, confirmPass)
                                },
                                onResetForgotPassword = { authViewModel.resetForgotPassword() },
                                onSecretAdminTrigger = {
                                    authViewModel.clearMessages()
                                    navController.navigate(Routes.ADMIN_AUTH)
                                },
                                onNavigateRegister = {
                                    authViewModel.clearMessages()
                                    navController.navigate(Routes.REGISTER)
                                },
                                onNavigateRegisterCustomer = {
                                    authViewModel.clearMessages()
                                    authViewModel.setRegistrationRole("CUSTOMER")
                                    navController.navigate(Routes.REGISTER_CUSTOMER)
                                },
                                onNavigateRegisterAgent = {
                                    authViewModel.clearMessages()
                                    authViewModel.setRegistrationRole("PICKUP_AGENT")
                                    navController.navigate(Routes.REGISTER_AGENT)
                                },
                                onClearMessages = { authViewModel.clearMessages() },
                            )
                        }

                        composable(Routes.ADMIN_AUTH) {
                            AdminAuthScreen(
                                state = authState,
                                onAdminLogin = { email, pass ->
                                    authViewModel.adminLogin(email, pass) { role ->
                                        navController.navigate(homeForRole(role)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onBack = {
                                    authViewModel.clearMessages()
                                    navController.popBackStack()
                                },
                                onClearMessages = { authViewModel.clearMessages() },
                            )
                        }

                        composable(Routes.REGISTER_CUSTOMER) {
                            LaunchedEffect(Unit) {
                                authViewModel.resetRegisterState()
                                authViewModel.setRegistrationRole("CUSTOMER")
                            }
                            RegisterScreen(
                                state = authState,
                                onSelectRole = { role -> authViewModel.setRegistrationRole(role) },
                                onDirectRegister = { role, name, email, phone, pass, confirmPass, details, dob, curAddr, aadhAddr, aadhNum, veh ->
                                    authViewModel.submitDirectRegistration(role, name, email, phone, pass, confirmPass, details, dob, curAddr, aadhAddr, aadhNum, veh) { userRole ->
                                        navController.navigate(homeForRole(userRole)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onSendRegisterOtp = { role, name, email, phone, pass, confirmPass ->
                                    authViewModel.sendRegisterOtp(role, name, email, phone, pass, confirmPass)
                                },
                                onVerifyRegisterOtp = { role, name, email, phone, pass, confirmPass, details, otp, dob, curAddr, aadhAddr, aadhNum, veh ->
                                    authViewModel.verifyRegisterOtp(role, name, email, phone, pass, confirmPass, details, otp, dob, curAddr, aadhAddr, aadhNum, veh) { userRole ->
                                        navController.navigate(homeForRole(userRole)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onUploadAgentDocument = { uri, docType -> authViewModel.uploadAgentDocument(uri, docType) },
                                onCheckAgentStatus = { email -> authViewModel.checkAgentStatus(email) },
                                onChangeEmail = { authViewModel.changeRegisterEmail() },
                                onGoToLoginWithEmail = { existingEmail ->
                                    authViewModel.goToLoginWithEmail(existingEmail)
                                    navController.navigate(Routes.LOGIN) {
                                        popUpTo(Routes.LOGIN) { inclusive = true }
                                    }
                                },
                                onBackToLogin = {
                                    authViewModel.resetRegisterState()
                                    navController.popBackStack()
                                },
                                onClearMessages = { authViewModel.clearMessages() },
                            )
                        }

                        composable(Routes.REGISTER_AGENT) {
                            LaunchedEffect(Unit) {
                                authViewModel.resetRegisterState()
                                authViewModel.setRegistrationRole("PICKUP_AGENT")
                            }
                            RegisterScreen(
                                state = authState,
                                onSelectRole = { role -> authViewModel.setRegistrationRole(role) },
                                onDirectRegister = { role, name, email, phone, pass, confirmPass, details, dob, curAddr, aadhAddr, aadhNum, veh ->
                                    authViewModel.submitDirectRegistration(role, name, email, phone, pass, confirmPass, details, dob, curAddr, aadhAddr, aadhNum, veh) { userRole ->
                                        navController.navigate(homeForRole(userRole)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onSendRegisterOtp = { role, name, email, phone, pass, confirmPass ->
                                    authViewModel.sendRegisterOtp(role, name, email, phone, pass, confirmPass)
                                },
                                onVerifyRegisterOtp = { role, name, email, phone, pass, confirmPass, details, otp, dob, curAddr, aadhAddr, aadhNum, veh ->
                                    authViewModel.verifyRegisterOtp(role, name, email, phone, pass, confirmPass, details, otp, dob, curAddr, aadhAddr, aadhNum, veh) { userRole ->
                                        navController.navigate(homeForRole(userRole)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onUploadAgentDocument = { uri, docType -> authViewModel.uploadAgentDocument(uri, docType) },
                                onCheckAgentStatus = { email -> authViewModel.checkAgentStatus(email) },
                                onChangeEmail = { authViewModel.changeRegisterEmail() },
                                onGoToLoginWithEmail = { existingEmail ->
                                    authViewModel.goToLoginWithEmail(existingEmail)
                                    navController.navigate(Routes.LOGIN) {
                                        popUpTo(Routes.LOGIN) { inclusive = true }
                                    }
                                },
                                onBackToLogin = {
                                    authViewModel.resetRegisterState()
                                    navController.popBackStack()
                                },
                                onClearMessages = { authViewModel.clearMessages() },
                            )
                        }

                        composable(Routes.REGISTER) {
                            RegisterScreen(
                                state = authState,
                                onSelectRole = { role -> authViewModel.setRegistrationRole(role) },
                                onDirectRegister = { role, name, email, phone, pass, confirmPass, details, dob, curAddr, aadhAddr, aadhNum, veh ->
                                    authViewModel.submitDirectRegistration(role, name, email, phone, pass, confirmPass, details, dob, curAddr, aadhAddr, aadhNum, veh) { userRole ->
                                        navController.navigate(homeForRole(userRole)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onSendRegisterOtp = { role, name, email, phone, pass, confirmPass ->
                                    authViewModel.sendRegisterOtp(role, name, email, phone, pass, confirmPass)
                                },
                                onVerifyRegisterOtp = { role, name, email, phone, pass, confirmPass, details, otp, dob, curAddr, aadhAddr, aadhNum, veh ->
                                    authViewModel.verifyRegisterOtp(role, name, email, phone, pass, confirmPass, details, otp, dob, curAddr, aadhAddr, aadhNum, veh) { userRole ->
                                        navController.navigate(homeForRole(userRole)) {
                                            popUpTo(Routes.LOGIN) { inclusive = true }
                                        }
                                    }
                                },
                                onUploadAgentDocument = { uri, docType -> authViewModel.uploadAgentDocument(uri, docType) },
                                onCheckAgentStatus = { email -> authViewModel.checkAgentStatus(email) },
                                onChangeEmail = { authViewModel.changeRegisterEmail() },
                                onGoToLoginWithEmail = { existingEmail ->
                                    authViewModel.goToLoginWithEmail(existingEmail)
                                    navController.navigate(Routes.LOGIN) {
                                        popUpTo(Routes.LOGIN) { inclusive = true }
                                    }
                                },
                                onBackToLogin = {
                                    authViewModel.resetRegisterState()
                                    navController.popBackStack()
                                },
                                onClearMessages = { authViewModel.clearMessages() },
                            )
                        }

                        // --- CUSTOMER FLOWS ---
                        composable(Routes.HOME) {
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                HomeScreen(
                                    session = session,
                                    isOnline = isOnline,
                                    recentPickups = pickupUiState.pickups,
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
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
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
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                PickupsScreen(
                                    session = session,
                                    uiState = pickupUiState,
                                    preselectedMaterial = preselectedPickupMaterial,
                                    onConsumePreselectedMaterial = { preselectedPickupMaterial = null },
                                    onSubmit = { weights, addrId, addrSnap, citySnap, pinSnap, slotId, slotLabel, date, notes, photos ->
                                        pickupViewModel.submitPickup(
                                            weights, addrId, addrSnap, citySnap, pinSnap, slotId, slotLabel, date, notes, photos,
                                            onSuccess = {},
                                        )
                                    },
                                    onRefresh = { pickupViewModel.refresh() },
                                    onCancelPickup = { pickupViewModel.cancelPickup(it) },
                                    onSubmitReview = { id, rating, comment ->
                                        pickupViewModel.submitReview(id, rating, comment)
                                    },
                                    onOpenPickupChat = { pickupId ->
                                        chatViewModel.openPickupConversation(pickupId) { convId ->
                                            navController.navigate(Routes.chatDetail(convId))
                                        }
                                    },
                                    onClearMessages = { pickupViewModel.clearMessages() },
                                )
                            }
                        }

                        // --- PICKUP AGENT FLOWS ---
                        composable(Routes.AGENT_JOBS) {
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                AgentJobsScreen(
                                    session = session,
                                    uiState = agentUiState,
                                    onRefresh = { agentViewModel.refresh() },
                                    onAccept = { agentViewModel.accept(it) },
                                    onStart = { agentViewModel.start(it) },
                                    onVerify = { id, weights, notes -> agentViewModel.verify(id, weights, notes) },
                                    onUploadWastePhoto = { id, uri -> agentViewModel.uploadWastePhoto(id, uri) },
                                    onComplete = { agentViewModel.complete(it) },
                                    onOpenChat = { pickupId ->
                                        chatViewModel.openPickupConversation(pickupId) { convId ->
                                            navController.navigate(Routes.chatDetail(convId))
                                        }
                                    },
                                )
                            }
                        }

                        // --- ADMIN FLOWS ---
                        composable(Routes.ADMIN_DASHBOARD) {
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                AdminDashboardScreen(
                                    uiState = adminUiState,
                                    onRefresh = { adminViewModel.refreshAll() },
                                    onGoPickups = { navigateTab(Routes.ADMIN_PICKUPS) },
                                    onGoManage = { navigateTab(Routes.ADMIN_MANAGE) },
                                )
                            }
                        }

                        composable(Routes.ADMIN_PICKUPS) {
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                AdminPickupsScreen(
                                    uiState = adminUiState,
                                    onRefresh = { adminViewModel.refreshAll() },
                                    onAssignAgent = { pickupId, agentId, note ->
                                        adminViewModel.assignAgent(pickupId, agentId, note)
                                    },
                                )
                            }
                        }

                        composable(Routes.ADMIN_MANAGE) {
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                AdminManageScreen(
                                    uiState = adminUiState,
                                    onRefresh = { adminViewModel.refreshAll() },
                                    onSelectAgentRequest = { adminViewModel.selectAgentRequest(it) },
                                    onApproveAgentRequest = { adminViewModel.approveAgentRequest(it) },
                                    onRejectAgentRequest = { id, reason -> adminViewModel.rejectAgentRequest(id, reason) },
                                    onRequestAgentCorrection = { id, notes -> adminViewModel.requestAgentCorrection(id, notes) },
                                    onLoadRequestDocs = { id -> adminViewModel.loadAgentRequestDocuments(id) },
                                    onClearRequestDocs = { adminViewModel.clearSelectedRequestDocs() },
                                    onCreateAgent = { name, email, phone, pass ->
                                        adminViewModel.createAgent(name, email, phone, pass)
                                    },
                                    onToggleUserStatus = { id, active ->
                                        adminViewModel.toggleUserStatus(id, active)
                                    },
                                    onUpdateMaterialRate = { mat, rate ->
                                        adminViewModel.updateMaterialRate(mat, rate)
                                    },
                                    onResolveComplaint = { id, res ->
                                        adminViewModel.resolveComplaint(id, res)
                                    },
                                )
                            }
                        }

                        // --- SHARED CHAT & PROFILE FLOWS ---
                        composable(Routes.CHAT) {
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                ChatInboxScreen(
                                    conversations = conversations,
                                    uiState = chatUiState,
                                    isSseConnected = isSocketConnected,
                                    onRefresh = { chatViewModel.refreshConversations() },
                                    onOpenNewChat = {
                                        chatViewModel.clearDiscoverySearch()
                                        navController.navigate(Routes.NEW_CHAT)
                                    },
                                    onOpenConversation = { id -> navController.navigate(Routes.chatDetail(id)) },
                                    hasPendingSharedContent = !pendingSharedText.isNullOrBlank() || pendingSharedUri != null,
                                    onDismissSharedContent = {
                                        pendingSharedText = null
                                        pendingSharedUri = null
                                    },
                                )
                            }
                        }

                        composable(Routes.NEW_CHAT) {
                            NewChatScreen(
                                myGoScrapId = session.goScrapId,
                                uiState = chatUiState,
                                onBack = { navController.popBackStack() },
                                onSearchById = { query -> chatViewModel.searchCustomerByGoScrapId(query) },
                                onStartDirectChat = { goScrapId ->
                                    chatViewModel.startDirectChatWithGoScrapId(goScrapId) { convId ->
                                        navController.navigate(Routes.chatDetail(convId)) {
                                            popUpTo(Routes.CHAT)
                                        }
                                    }
                                },
                                onStartSupportChat = {
                                    chatViewModel.openConversationWithUser("support") { convId ->
                                        navController.navigate(Routes.chatDetail(convId)) {
                                            popUpTo(Routes.CHAT)
                                        }
                                    }
                                },
                                onToggleBlock = { userId, currentlyBlocked ->
                                    chatViewModel.toggleBlock(userId, currentlyBlocked = currentlyBlocked)
                                },
                                onReport = { userId, reason, details ->
                                    chatViewModel.reportUser(userId, "", reason, details)
                                },
                                onClearSearch = { chatViewModel.clearDiscoverySearch() },
                            )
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

                            LaunchedEffect(conversation?.id ?: conversationId) {
                                val target = conversation ?: com.zovial.goscrap.data.local.db.ConversationEntity(
                                    id = conversationId,
                                    peerId = "",
                                    peerName = "Conversation",
                                    peerAvatarUrl = "",
                                    peerOnline = false,
                                    peerLastSeen = "",
                                    lastMessage = "",
                                    lastMessageAt = "",
                                    unreadCount = 0,
                                    isPeerTyping = false,
                                    isParticipantA = true,
                                    isBlocked = false,
                                )
                                chatViewModel.loadInitialMessages(target)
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
                                onToggleMute = { convId, currentlyMuted ->
                                    chatViewModel.toggleMute(convId, currentlyMuted)
                                },
                                onToggleBlock = { peerId, currentlyBlocked ->
                                    chatViewModel.toggleBlock(peerId, conversationId, currentlyBlocked)
                                },
                                onViewPublicProfile = { peerId -> chatViewModel.loadPublicProfile(peerId) },
                                onDismissPublicProfile = { chatViewModel.dismissInspectedProfile() },
                                onReport = { peerId, reason, details ->
                                    chatViewModel.reportUser(peerId, conversationId, reason, details)
                                },
                                onClearMessages = { chatViewModel.clearMessages() },
                                initialSharedText = pendingSharedText,
                                initialSharedUri = pendingSharedUri,
                                onConsumeSharedContent = {
                                    pendingSharedText = null
                                    pendingSharedUri = null
                                },
                            )
                        }

                        composable(Routes.PROFILE) {
                            Box(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                                ProfileScreen(
                                    session = session,
                                    uiState = profileUiState,
                                    unreadNotifications = unreadNotifications,
                                    onUpdateProfile = { name, phone ->
                                        profileViewModel.updateProfile(name, phone)
                                    },
                                    onUploadAvatar = { profileViewModel.uploadAvatar(it) },
                                    onOpenAddresses = { navController.navigate(Routes.ADDRESSES) },
                                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                    onOpenSupport = { navController.navigate(Routes.SUPPORT) },
                                    onSwitchAccount = { targetEmail ->
                                        profileViewModel.logout {
                                            authViewModel.prepareSwitchEmail(targetEmail)
                                            navController.navigate(Routes.LOGIN) {
                                                popUpTo(0) { inclusive = true }
                                            }
                                        }
                                    },
                                    onRemoveSavedAccount = { profileViewModel.removeSavedAccount(it) },
                                    onLogout = {
                                        profileViewModel.logout {
                                            authViewModel.prepareSwitchEmail("")
                                            navController.navigate(Routes.LOGIN) {
                                                popUpTo(0) { inclusive = true }
                                            }
                                        }
                                    },
                                    onLogoutAllDevices = {
                                        profileViewModel.logoutAllDevices {
                                            authViewModel.prepareSwitchEmail("")
                                            navController.navigate(Routes.LOGIN) {
                                                popUpTo(0) { inclusive = true }
                                            }
                                        }
                                    },
                                    onClearMessages = { profileViewModel.clearMessages() },
                                )
                            }
                        }

                        composable(Routes.ADDRESSES) {
                            AddressesScreen(
                                addresses = profileUiState.addresses,
                                uiState = profileUiState,
                                onBack = { navController.popBackStack() },
                                onLoad = { profileViewModel.loadAddresses() },
                                onCreate = { label, line1, city, pin ->
                                    profileViewModel.createAddress(label, line1, city, pin)
                                },
                                onSetDefault = { profileViewModel.setDefaultAddress(it) },
                                onDelete = { profileViewModel.deleteAddress(it) },
                            )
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
                                onToggleShowOnlineStatus = { profileViewModel.setShowOnlineStatus(it) },
                                onToggleShowLastSeen = { profileViewModel.setShowLastSeen(it) },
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
                    role = session.role,
                    showBottomBar = currentRoute in bottomNavRoutes,
                    currentRoute = currentRoute,
                    unreadChats = unreadChats,
                    onNavigateTab = navigateTab,
                ) {
                    contentNav()
                }

                AppUpdateDialog(
                    state = updateState,
                    onStartDownload = {
                        val info = when (val s = updateState) {
                            is AppUpdateState.Available -> s.info
                            is AppUpdateState.Failed -> s.info
                            else -> null
                        }
                        if (info != null) startUpdateDownload(info)
                    },
                    onOpenPermissionSettings = {
                        AppUpdateManager.openInstallPermissionSettings(this@MainActivity)
                    },
                    onInstallNow = {
                        val s = updateState as? AppUpdateState.ReadyToInstall ?: return@AppUpdateDialog
                        AppUpdateManager.launchInstaller(this@MainActivity, s.apkFile)
                    },
                    onDismiss = { updateState = AppUpdateState.Idle },
                )
            }
        }
    }
}
