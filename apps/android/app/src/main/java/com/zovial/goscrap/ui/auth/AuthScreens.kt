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
    onLogin: (String, String) -> Unit,
    onRetryHealth: () -> Unit,
    onNavigateRegister: () -> Unit,
    onClearMessages: () -> Unit,
) {
    var email by remember { mutableStateOf("") }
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
        Spacer(Modifier.height(24.dp))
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
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                onClearMessages()
            },
            label = { Text("Email address") },
            leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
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
            onClick = { onLogin(email, password) },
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
                Text("SIGN IN", fontWeight = FontWeight.Bold)
            }
        }

        if (BuildConfig.DEBUG) {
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
                        onLogin(email, password)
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
                        onLogin(email, password)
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
                        onLogin(email, password)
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
            Text("Create a new Customer account")
        }
    }
}

@Composable
fun RegisterScreen(
    state: AuthUiState,
    onRegister: (name: String, email: String, phone: String, pass: String, confirm: String) -> Unit,
    onBackToLogin: () -> Unit,
    onClearMessages: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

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
        Spacer(Modifier.height(24.dp))
        Text("NEW CUSTOMER", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
        Spacer(Modifier.height(6.dp))
        Text("Create Account", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(20.dp))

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
            label = { Text("Phone (+91)") },
            leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it; onClearMessages() },
            label = { Text("Password (min 6 chars)") },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it; onClearMessages() },
            label = { Text("Confirm password") },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))

        if (state.error != null) {
            AuthBanner(message = state.error, isError = true)
            Spacer(Modifier.height(12.dp))
        }

        Button(
            onClick = { onRegister(name, email, phone, password, confirmPassword) },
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
                Text("CREATE ACCOUNT", fontWeight = FontWeight.Bold)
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
