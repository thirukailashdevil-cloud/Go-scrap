package com.zovial.goscrap.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.ui.components.GoScrapBrandMark

@Composable
fun LoginScreen(
    state: AuthUiState,
    onSendLoginOtp: (String) -> Unit,
    onVerifyLoginOtp: (String, String) -> Unit,
    onChangeLoginEmail: () -> Unit,
    onLoginWithPassword: (String, String) -> Unit,
    onRetryHealth: () -> Unit,
    onNavigateRegister: () -> Unit,
    onClearMessages: () -> Unit,
) {
    var useOtpMode by remember { mutableStateOf(true) }
    var email by remember(state.prefillEmail) { mutableStateOf(state.prefillEmail) }
    var otp by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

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
        Spacer(Modifier.height(20.dp))
        Text(
            text = "ACCESS PORTAL",
            style = MaterialTheme.typography.labelMedium,
            color = GoScrapColors.EcoGreen,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Sign in to GO SCRAP",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = state.backendStatus,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetryHealth) {
                Text("Ping", color = GoScrapColors.EcoGreen)
            }
        }
        Spacer(Modifier.height(12.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = useOtpMode,
                onClick = {
                    useOtpMode = true
                    onClearMessages()
                },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = GoScrapColors.EcoGreenMutedBg,
                    activeContentColor = GoScrapColors.EcoGreen,
                ),
            ) { Text("Email OTP") }
            SegmentedButton(
                selected = !useOtpMode,
                onClick = {
                    useOtpMode = false
                    onClearMessages()
                },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = GoScrapColors.EcoGreenMutedBg,
                    activeContentColor = GoScrapColors.EcoGreen,
                ),
            ) { Text("Password") }
        }

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                onClearMessages()
            },
            label = { Text("Registered Email address") },
            leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
            enabled = !(useOtpMode && state.otpSentForLogin),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )

        if (useOtpMode) {
            if (state.otpSentForLogin) {
                Spacer(Modifier.height(14.dp))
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
                Spacer(Modifier.height(8.dp))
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
                        Text("Change Email", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            color = GoScrapColors.EcoGreen,
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    onClearMessages()
                },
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
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(16.dp))

        if (state.error != null) {
            AuthBanner(message = state.error, isError = true)
            Spacer(Modifier.height(12.dp))
        }
        if (state.infoMessage != null) {
            AuthBanner(message = state.infoMessage, isError = false)
            Spacer(Modifier.height(12.dp))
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
                val label = when {
                    useOtpMode && !state.otpSentForLogin -> "SEND LOGIN OTP"
                    useOtpMode && state.otpSentForLogin -> "VERIFY & SIGN IN"
                    else -> "SIGN IN"
                }
                Text(label, fontWeight = FontWeight.Bold)
            }
        }

        if (BuildConfig.DEBUG && !useOtpMode) {
            Spacer(Modifier.height(18.dp))
            Text(
                text = "QUICK DEV ROLE SIGN-IN",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        email = "customer@goscrap.in"
                        password = "GoScrap@2026"
                        onLoginWithPassword(email, password)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !state.isLoading,
                ) {
                    Text("Customer", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        email = "agent@goscrap.in"
                        password = "GoScrap@2026"
                        onLoginWithPassword(email, password)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !state.isLoading,
                ) {
                    Text("Agent", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        email = "admin@goscrap.in"
                        password = "GoScrap@2026"
                        onLoginWithPassword(email, password)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !state.isLoading,
                ) {
                    Text("Admin", maxLines = 1)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        OutlinedButton(
            onClick = onNavigateRegister,
            enabled = !state.isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Text("Create a new Customer account (OTP)")
        }
    }
}

@Composable
fun RegisterScreen(
    state: AuthUiState,
    onSendRegisterOtp: (name: String, email: String, phone: String, pass: String) -> Unit,
    onVerifyRegisterOtp: (name: String, email: String, phone: String, pass: String, otp: String) -> Unit,
    onChangeEmail: () -> Unit,
    onBackToLogin: () -> Unit,
    onClearMessages: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }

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
        Spacer(Modifier.height(20.dp))
        Text("NEW CUSTOMER", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (state.otpSentForRegister) "Verify Email OTP" else "Create Customer Account",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (state.otpSentForRegister) {
                "Enter the 6-digit code sent to ${state.pendingEmail} to verify your email and receive your GoScrap Customer ID."
            } else {
                "Register with your email to verify via OTP and get a unique GoScrap ID (e.g. GS-100001)."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))

        if (!state.otpSentForRegister) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; onClearMessages() },
                label = { Text("Full name") },
                leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = email,
                onValueChange = { email = it; onClearMessages() },
                label = { Text("Email address") },
                leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it; onClearMessages() },
                label = { Text("Phone (optional)") },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it; onClearMessages() },
                label = { Text("Password (optional, min 6 chars)") },
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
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
            Spacer(Modifier.height(8.dp))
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
                    onClick = { onSendRegisterOtp(name, email, phone, password) },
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
            Spacer(Modifier.height(12.dp))
        }
        if (state.infoMessage != null) {
            AuthBanner(message = state.infoMessage, isError = false)
            Spacer(Modifier.height(12.dp))
        }

        Button(
            onClick = {
                if (state.otpSentForRegister) {
                    onVerifyRegisterOtp(name, email, phone, password, otp)
                } else {
                    onSendRegisterOtp(name, email, phone, password)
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
                    text = if (state.otpSentForRegister) "VERIFY & CREATE ACCOUNT" else "SEND VERIFICATION OTP",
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
