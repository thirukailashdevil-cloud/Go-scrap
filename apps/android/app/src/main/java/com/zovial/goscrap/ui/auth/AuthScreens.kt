package com.zovial.goscrap.ui.auth

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.R
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.ui.components.GoScrapBrandMark
import kotlinx.coroutines.withTimeoutOrNull

private val EcoDarkGreen = Color(0xFF0F291E)
private val EcoLeafGreen = Color(0xFF1B8A3D)
private val EcoSoftTint = Color(0xFFF3FAF4)
private val EcoFieldBorder = Color(0xFFD8E6DB)

@Composable
fun LoginScreen(
    state: AuthUiState,
    onSendLoginOtp: (String) -> Unit,
    onVerifyLoginOtp: (String, String) -> Unit,
    onChangeLoginEmail: () -> Unit,
    onLoginWithPassword: (String, String) -> Unit,
    onSendForgotPasswordCode: (String) -> Unit = {},
    onResetPassword: (email: String, code: String, newPass: String, confirmPass: String) -> Unit = { _, _, _, _ -> },
    onResetForgotPassword: () -> Unit = {},
    onSecretAdminTrigger: () -> Unit,
    onNavigateRegister: () -> Unit,
    onNavigateRegisterCustomer: () -> Unit = onNavigateRegister,
    onNavigateRegisterAgent: () -> Unit = onNavigateRegister,
    onClearMessages: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var useOtpMode by remember { mutableStateOf(true) }
    var email by remember(state.prefillEmail) { mutableStateOf(state.prefillEmail) }
    var otp by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var fpEmail by remember { mutableStateOf("") }
    var fpCode by remember { mutableStateOf("") }
    var fpNewPass by remember { mutableStateOf("") }
    var fpConfirmPass by remember { mutableStateOf("") }
    var fpShowNewPass by remember { mutableStateOf(false) }
    var fpShowConfirmPass by remember { mutableStateOf(false) }

    if (showForgotPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showForgotPasswordDialog = false
                onResetForgotPassword()
            },
            title = { Text("Reset Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (state.forgotPasswordStep) {
                        0 -> {
                            Text("Enter your registered email address to receive a 6-digit password reset code.")
                            OutlinedTextField(
                                value = fpEmail,
                                onValueChange = { fpEmail = it },
                                label = { Text("Registered Email") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        1 -> {
                            Text("Enter the 6-digit code sent to ${state.forgotPasswordEmail} and choose a new password.")
                            OutlinedTextField(
                                value = fpCode,
                                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) fpCode = it },
                                label = { Text("6-digit Reset Code") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = fpNewPass,
                                onValueChange = { fpNewPass = it },
                                label = { Text("New Password (min 6 chars)") },
                                singleLine = true,
                                visualTransformation = if (fpShowNewPass) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { fpShowNewPass = !fpShowNewPass }) {
                                        Icon(
                                            if (fpShowNewPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = if (fpShowNewPass) "Hide new password" else "Show new password",
                                            tint = Color(0xFF64748B),
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = fpConfirmPass,
                                onValueChange = { fpConfirmPass = it },
                                label = { Text("Confirm New Password") },
                                singleLine = true,
                                visualTransformation = if (fpShowConfirmPass) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { fpShowConfirmPass = !fpShowConfirmPass }) {
                                        Icon(
                                            if (fpShowConfirmPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = if (fpShowConfirmPass) "Hide confirm password" else "Show confirm password",
                                            tint = Color(0xFF64748B),
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        else -> {
                            Text(
                                state.forgotPasswordMessage ?: "Password reset successfully. Sign in with your new password.",
                                color = EcoLeafGreen,
                            )
                        }
                    }
                    state.forgotPasswordError?.let {
                        Text(it, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.forgotPasswordStep == 1 && state.forgotPasswordMessage != null) {
                        Text(state.forgotPasswordMessage, color = EcoLeafGreen, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                when (state.forgotPasswordStep) {
                    0 -> Button(
                        onClick = { onSendForgotPasswordCode(fpEmail) },
                        enabled = !state.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = EcoLeafGreen, contentColor = Color.White),
                    ) { Text(if (state.isLoading) "Sending..." else "Send Code") }
                    1 -> Button(
                        onClick = { onResetPassword(state.forgotPasswordEmail, fpCode, fpNewPass, fpConfirmPass) },
                        enabled = !state.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = EcoLeafGreen, contentColor = Color.White),
                    ) { Text(if (state.isLoading) "Resetting..." else "Reset Password") }
                    else -> TextButton(
                        onClick = {
                            showForgotPasswordDialog = false
                            fpEmail = ""
                            fpCode = ""
                            fpNewPass = ""
                            fpConfirmPass = ""
                            fpShowNewPass = false
                            fpShowConfirmPass = false
                            onResetForgotPassword()
                        },
                    ) { Text("Done", color = EcoLeafGreen) }
                }
            },
            dismissButton = {
                if (state.forgotPasswordStep != 2) {
                    TextButton(
                        onClick = {
                            showForgotPasswordDialog = false
                            onResetForgotPassword()
                        },
                    ) { Text("Cancel") }
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(EcoSoftTint, Color.White, Color.White, Color(0xFFEAF7ED)),
                ),
            ),
    ) {
        EcoBackdropArtwork(modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))

            // GO SCRAP Brand Logo — long-pressing for 5 seconds opens discreet Admin Authentication
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val releasedEarly = withTimeoutOrNull(5000L) {
                                waitForUpOrCancellation()
                            }
                            if (releasedEarly == null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSecretAdminTrigger()
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.goscrap_brand_logo),
                    contentDescription = "GO SCRAP Universal Recycling Solutions",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .fillMaxWidth(0.58f),
                )
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = "Welcome Back!",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = EcoDarkGreen,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Sign in to continue to GoScrap",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFF475569),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xFF4ADE80), EcoLeafGreen)),
                    ),
            )

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                FilterChip(
                    selected = useOtpMode,
                    onClick = {
                        useOtpMode = true
                        onClearMessages()
                    },
                    label = { Text("Email OTP") },
                    leadingIcon = { Icon(Icons.Outlined.MarkEmailRead, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                Spacer(Modifier.width(10.dp))
                FilterChip(
                    selected = !useOtpMode,
                    onClick = {
                        useOtpMode = false
                        onChangeLoginEmail()
                        onClearMessages()
                    },
                    label = { Text("Password") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
            }
            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    onClearMessages()
                },
                placeholder = { Text(if (useOtpMode) "Email address" else "Email or GoScrap ID (e.g. GS-100001)") },
                leadingIcon = {
                    Icon(Icons.Outlined.MailOutline, contentDescription = null, tint = Color(0xFF64748B))
                },
                enabled = !(useOtpMode && state.otpSentForLogin),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White.copy(alpha = 0.94f),
                    focusedBorderColor = EcoLeafGreen,
                    unfocusedBorderColor = EcoFieldBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (useOtpMode) {
                if (state.otpSentForLogin) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = otp,
                        onValueChange = { input ->
                            if (input.length <= 6 && input.all { it.isDigit() }) {
                                otp = input
                                onClearMessages()
                            }
                        },
                        placeholder = { Text("6-digit Email OTP") },
                        leadingIcon = {
                            Icon(Icons.Outlined.Pin, contentDescription = null, tint = Color(0xFF64748B))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White.copy(alpha = 0.94f),
                            focusedBorderColor = EcoLeafGreen,
                            unfocusedBorderColor = EcoFieldBorder,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                otp = ""
                                onChangeLoginEmail()
                            },
                        ) {
                            Text("Change Email", color = Color(0xFF64748B))
                        }
                        TextButton(
                            onClick = { onSendLoginOtp(email) },
                            enabled = !state.isLoading && state.otpResendSecondsLeft == 0,
                        ) {
                            Text(
                                text = if (state.otpResendSecondsLeft > 0) {
                                    "Resend in ${state.otpResendSecondsLeft}s"
                                } else {
                                    "Resend OTP"
                                },
                                color = EcoLeafGreen,
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        onClearMessages()
                    },
                    placeholder = { Text("Password") },
                    leadingIcon = {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = Color(0xFF64748B))
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "Toggle password",
                                tint = Color(0xFF64748B),
                            )
                        }
                    },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White.copy(alpha = 0.94f),
                        focusedBorderColor = EcoLeafGreen,
                        unfocusedBorderColor = EcoFieldBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(14.dp))

            if (state.error != null) {
                AuthBanner(message = state.error, isError = true)
                Spacer(Modifier.height(10.dp))
            }
            if (state.infoMessage != null) {
                AuthBanner(message = state.infoMessage, isError = false)
                Spacer(Modifier.height(10.dp))
            }

            Button(
                onClick = {
                    when {
                        useOtpMode && !state.otpSentForLogin -> onSendLoginOtp(email)
                        useOtpMode && state.otpSentForLogin -> onVerifyLoginOtp(email, otp)
                        else -> onLoginWithPassword(email, password)
                    }
                },
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EcoLeafGreen,
                    contentColor = Color.White,
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp),
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    val label = when {
                        useOtpMode && !state.otpSentForLogin -> "SEND LOGIN OTP"
                        useOtpMode && state.otpSentForLogin -> "VERIFY & SIGN IN"
                        else -> "SIGN IN"
                    }
                    Text(label, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        fpEmail = email
                        onResetForgotPassword()
                        showForgotPasswordDialog = true
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text("Forgot Password?", style = MaterialTheme.typography.labelMedium, color = EcoLeafGreen)
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onNavigateRegisterCustomer,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White.copy(alpha = 0.92f)),
                border = BorderStroke(1.dp, EcoFieldBorder),
            ) {
                Icon(Icons.Outlined.PersonAddAlt, contentDescription = null, tint = EcoLeafGreen, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Create New Customer Account",
                    color = EcoDarkGreen,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onNavigateRegisterAgent,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White.copy(alpha = 0.92f)),
                border = BorderStroke(1.dp, EcoFieldBorder),
            ) {
                Icon(Icons.Outlined.TwoWheeler, contentDescription = null, tint = EcoLeafGreen, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Register as Pickup Agent",
                    color = EcoDarkGreen,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onSecretAdminTrigger,
                enabled = !state.isLoading,
            ) {
                Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Admin Login (Restricted)", style = MaterialTheme.typography.labelMedium, color = Color(0xFF64748B))
            }

            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Together for a Cleaner Tomorrow",
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                    color = EcoDarkGreen.copy(alpha = 0.78f),
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = EcoLeafGreen,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun EcoBackdropArtwork(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Top soft green organic wave
        val topWave = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.14f)
            cubicTo(w * 0.72f, h * 0.19f, w * 0.32f, h * 0.04f, 0f, h * 0.10f)
            close()
        }
        drawPath(
            path = topWave,
            brush = Brush.linearGradient(
                colors = listOf(Color(0x5522C55E), Color(0x2816A34A)),
            ),
        )

        // Subtle eco globe accent on top right
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x454ADE80), Color(0x1816A34A), Color.Transparent),
                center = Offset(w * 0.90f, h * 0.14f),
                radius = w * 0.30f,
            ),
            radius = w * 0.25f,
            center = Offset(w * 0.90f, h * 0.14f),
        )

        // Faint eco skyline blocks above footer wave
        val baseLine = h * 0.92f
        val barHeights = listOf(0.05f, 0.09f, 0.06f, 0.11f, 0.07f, 0.04f)
        barHeights.forEachIndexed { idx, frac ->
            val left = w * (0.04f + idx * 0.06f)
            val bh = h * frac
            drawRect(
                color = Color(0x1616A34A),
                topLeft = Offset(left, baseLine - bh),
                size = Size(w * 0.045f, bh),
            )
        }

        // Bottom layered eco green waves
        val bottomBack = Path().apply {
            moveTo(0f, h * 0.91f)
            cubicTo(w * 0.30f, h * 0.87f, w * 0.68f, h * 0.95f, w, h * 0.89f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(path = bottomBack, color = Color(0x4422C55E))

        val bottomFront = Path().apply {
            moveTo(0f, h * 0.935f)
            cubicTo(w * 0.28f, h * 0.97f, w * 0.65f, h * 0.905f, w, h * 0.945f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(
            path = bottomFront,
            brush = Brush.horizontalGradient(listOf(Color(0xFF166534), EcoLeafGreen)),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAuthScreen(
    state: AuthUiState,
    onAdminLogin: (String, String) -> Unit,
    onBack: () -> Unit,
    onClearMessages: () -> Unit,
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Administrator Access") },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = EcoLeafGreen.copy(alpha = 0.14f),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.AdminPanelSettings,
                            contentDescription = null,
                            tint = EcoLeafGreen,
                        )
                    }
                }
                Column {
                    Text(
                        "RESTRICTED PORTAL",
                        style = MaterialTheme.typography.labelMedium,
                        color = EcoLeafGreen,
                    )
                    Text(
                        "Server-Verified Admin Sign-In",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Text(
                text = "Enter your registered GoScrap administrator credentials. Customer and Pickup Agent accounts are rejected by the backend.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = email,
                onValueChange = { email = it; onClearMessages() },
                label = { Text("Administrator Username") },
                placeholder = { Text("e.g. Nithu") },
                leadingIcon = { Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it; onClearMessages() },
                label = { Text("Password") },
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = "Toggle password",
                        )
                    }
                },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.error != null) {
                AuthBanner(message = state.error, isError = true)
            }

            Button(
                onClick = { onAdminLogin(email, password) },
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EcoDarkGreen,
                    contentColor = Color.White,
                ),
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("VERIFY & SIGN IN AS ADMIN", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun RegisterScreen(
    state: AuthUiState,
    onSelectRole: (String) -> Unit,
    onDirectRegister: (role: String, name: String, email: String, phone: String, pass: String, confirmPass: String, details: String, dob: String, currentAddr: String, aadhaarAddr: String, aadhaarNum: String, vehicle: String) -> Unit,
    onSendRegisterOtp: (role: String, name: String, email: String, phone: String, pass: String, confirmPass: String) -> Unit,
    onVerifyRegisterOtp: (role: String, name: String, email: String, phone: String, pass: String, confirmPass: String, details: String, otp: String, dob: String, currentAddr: String, aadhaarAddr: String, aadhaarNum: String, vehicle: String) -> Unit,
    onUploadAgentDocument: (uri: Uri, docType: String) -> Unit = { _, _ -> },
    onCheckAgentStatus: (email: String) -> Unit,
    onChangeEmail: () -> Unit,
    onBackToLogin: () -> Unit,
    onGoToLoginWithEmail: (email: String) -> Unit = { onBackToLogin() },
    onClearMessages: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var dob by rememberSaveable { mutableStateOf("") }
    var currentAddress by rememberSaveable { mutableStateOf("") }
    var aadhaarAddress by rememberSaveable { mutableStateOf("") }
    var aadhaarNumber by rememberSaveable { mutableStateOf("") }
    var vehicleInfo by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var applicationDetails by rememberSaveable { mutableStateOf("") }
    var otp by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var pendingDocType by remember { mutableStateOf<String?>(null) }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        val dt = pendingDocType
        if (uri != null && dt != null) {
            onUploadAgentDocument(uri, dt)
        }
        pendingDocType = null
    }

    val isAgentRole = state.registrationRole == "PICKUP_AGENT"
    val submittedAgent = state.agentRequestSubmitted

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        GoScrapBrandMark()
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (isAgentRole) "AGENT APPLICATION" else "NEW CUSTOMER",
            style = MaterialTheme.typography.labelMedium,
            color = GoScrapColors.EcoGreen,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                submittedAgent != null -> "Awaiting Admin Approval"
                state.otpSentForRegister -> "Verify Email OTP"
                isAgentRole -> "Apply as Pickup Agent"
                else -> "Create Customer Account"
            },
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                submittedAgent != null ->
                    "Your verified Agent request is queued for Administrator review. You can sign in once approved."
                state.otpSentForRegister ->
                    "Enter the 6-digit verification code sent to ${state.pendingEmail}."
                isAgentRole ->
                    if (state.registrationOtpRequired) {
                        "Verify your email OTP and submit an Agent registration request for Administrator review."
                    } else {
                        "Submit your Pickup Agent application for Administrator review and approval."
                    }
                else ->
                    if (state.registrationOtpRequired) {
                        "Complete your profile and verify your email OTP to receive your unique GoScrap Customer ID."
                    } else {
                        "Complete your profile to receive your unique GoScrap Customer ID."
                    }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))

        if (submittedAgent != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, GoScrapColors.EcoGreen.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("APPLICATION DETAILS", style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)
                    Text("Applicant: ${submittedAgent.fullName}", fontWeight = FontWeight.Bold)
                    Text("Email: ${submittedAgent.email}")
                    Text("Phone: ${submittedAgent.phone}")
                    Text("Status: ${state.agentStatusResult?.status ?: submittedAgent.status}", color = GoScrapColors.WarningAmber, fontWeight = FontWeight.SemiBold)
                    state.agentStatusResult?.rejectionReason?.takeIf { it.isNotBlank() }?.let { reason ->
                        Text("Reason: $reason", color = GoScrapColors.ErrorCoral)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (state.error != null) {
                AuthBanner(message = state.error, isError = true)
                Spacer(Modifier.height(10.dp))
            }
            if (state.infoMessage != null) {
                AuthBanner(message = state.infoMessage, isError = false)
                Spacer(Modifier.height(10.dp))
            }
            OutlinedButton(
                onClick = { onCheckAgentStatus(submittedAgent.email) },
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Check Approval Status")
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onBackToLogin,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoScrapColors.EcoGreen,
                    contentColor = GoScrapColors.PureWhite,
                ),
            ) {
                Text("BACK TO SIGN IN", fontWeight = FontWeight.Bold)
            }
        } else {
            if (!state.otpSentForRegister) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilterChip(
                        selected = !isAgentRole,
                        onClick = { onSelectRole("CUSTOMER") },
                        label = { Text("Customer") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = isAgentRole,
                        onClick = { onSelectRole("PICKUP_AGENT") },
                        label = { Text("Pickup Agent") },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; onClearMessages() },
                    label = { Text("Full name") },
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; onClearMessages() },
                    label = { Text("Email address") },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it; onClearMessages() },
                    label = { Text("Mobile number") },
                    leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))

                if (isAgentRole) {
                    OutlinedTextField(
                        value = dob,
                        onValueChange = { dob = it; onClearMessages() },
                        label = { Text("Date of Birth / Age") },
                        placeholder = { Text("e.g. 1995-04-12") },
                        leadingIcon = { Icon(Icons.Outlined.CalendarToday, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = currentAddress,
                        onValueChange = { currentAddress = it; onClearMessages() },
                        label = { Text("Current Residential Address") },
                        leadingIcon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = aadhaarAddress,
                        onValueChange = { aadhaarAddress = it; onClearMessages() },
                        label = { Text("Address as on Aadhaar") },
                        leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = aadhaarNumber,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }
                            if (digits.length <= 12) aadhaarNumber = digits
                            onClearMessages()
                        },
                        label = { Text("Aadhaar Number (stored masked only)") },
                        placeholder = { Text("12-digit number (masked as XXXX-XXXX-1234)") },
                        leadingIcon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = vehicleInfo,
                        onValueChange = { vehicleInfo = it; onClearMessages() },
                        label = { Text("Vehicle Info / Service Zone") },
                        placeholder = { Text("e.g. Cargo bike, North Chennai") },
                        leadingIcon = { Icon(Icons.Outlined.TwoWheeler, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("KYC DOCUMENTS (PRIVATE STORAGE)", style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)
                            listOf(
                                Triple("profile", "Profile Photo", state.agentProfilePhotoKey != null),
                                Triple("aadhaar", "Aadhaar Card (Mandatory)", state.agentAadhaarDocKey != null),
                                Triple("pan", "PAN Card (Optional)", state.agentPanDocKey != null),
                                Triple("driving_license", "Driving Licence (Optional)", state.agentDlDocKey != null),
                            ).forEach { (key, label, uploaded) ->
                                OutlinedButton(
                                    onClick = {
                                        pendingDocType = key
                                        docPickerLauncher.launch("*/*")
                                    },
                                    enabled = !state.isUploadingDoc,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(
                                        if (uploaded) Icons.Outlined.CheckCircle else Icons.Outlined.UploadFile,
                                        contentDescription = null,
                                        tint = if (uploaded) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (uploaded) "$label ✓" else "Upload $label")
                                }
                            }
                            if (state.isUploadingDoc) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GoScrapColors.EcoGreen)
                            }
                            state.agentDocUploadStatus?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; onClearMessages() },
                    label = { Text("Password (min 6 chars)") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "Toggle password",
                            )
                        }
                    },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; onClearMessages() },
                    label = { Text("Confirm password") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedTextField(
                    value = otp,
                    onValueChange = { input ->
                        if (input.length <= 6 && input.all { it.isDigit() }) {
                            otp = input
                            onClearMessages()
                        }
                    },
                    label = { Text("6-digit Email OTP") },
                    leadingIcon = { Icon(Icons.Outlined.Pin, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Code expires in 5 minutes • Never share this code with anyone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            otp = ""
                            onChangeEmail()
                        },
                    ) {
                        Text("Change Email", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(
                        onClick = {
                            onSendRegisterOtp(
                                state.registrationRole,
                                name,
                                email,
                                phone,
                                password,
                                confirmPassword,
                            )
                        },
                        enabled = !state.isLoading && state.otpResendSecondsLeft == 0,
                    ) {
                        Text(
                            text = if (state.otpResendSecondsLeft > 0) {
                                "Resend in ${state.otpResendSecondsLeft}s"
                            } else {
                                "Resend OTP"
                            },
                            color = GoScrapColors.EcoGreen,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (state.error != null) {
                AuthBanner(message = state.error, isError = true)
                if (state.showLoginCtaFromRegister) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { onGoToLoginWithEmail(state.lastRegisterEmail.ifBlank { email }) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EcoDarkGreen,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Outlined.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("LOG IN TO EXISTING ACCOUNT", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (state.infoMessage != null) {
                AuthBanner(message = state.infoMessage, isError = false)
                Spacer(Modifier.height(12.dp))
            }

            Button(
                onClick = {
                    if (state.otpSentForRegister) {
                        onVerifyRegisterOtp(
                            state.registrationRole,
                            name,
                            email,
                            phone,
                            password,
                            confirmPassword,
                            applicationDetails,
                            otp,
                            dob,
                            currentAddress,
                            aadhaarAddress,
                            aadhaarNumber,
                            vehicleInfo,
                        )
                    } else if (state.registrationOtpRequired) {
                        onSendRegisterOtp(
                            state.registrationRole,
                            name,
                            email,
                            phone,
                            password,
                            confirmPassword,
                        )
                    } else {
                        onDirectRegister(
                            state.registrationRole,
                            name,
                            email,
                            phone,
                            password,
                            confirmPassword,
                            applicationDetails,
                            dob,
                            currentAddress,
                            aadhaarAddress,
                            aadhaarNumber,
                            vehicleInfo,
                        )
                    }
                },
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoScrapColors.EcoGreen,
                    contentColor = GoScrapColors.PureWhite,
                ),
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = GoScrapColors.PureWhite)
                } else {
                    Text(
                        text = when {
                            state.otpSentForRegister && isAgentRole -> "VERIFY OTP & SUBMIT APPLICATION"
                            state.otpSentForRegister -> "VERIFY & CREATE ACCOUNT"
                            state.registrationOtpRequired -> "SEND VERIFICATION OTP"
                            isAgentRole -> "SUBMIT AGENT APPLICATION"
                            else -> "CREATE CUSTOMER ACCOUNT"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            TextButton(
                onClick = onBackToLogin,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("Already have an account? Sign in", color = GoScrapColors.EcoGreen)
            }
        }
    }
}

@Composable
private fun AuthBanner(message: String, isError: Boolean) {
    val color = if (isError) GoScrapColors.ErrorCoral else GoScrapColors.EcoGreen
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            modifier = Modifier.padding(12.dp),
        )
    }
}
