package com.zovial.goscrap.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.data.local.UserSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val infoMessage: String? = null,
    val backendStatus: String = "Connecting to GoScrap API...",
    val otpSentForLogin: Boolean = false,
    val otpSentForRegister: Boolean = false,
    val pendingEmail: String = "",
    val otpResendSecondsLeft: Int = 0,
    val prefillEmail: String = "",
)

class AuthViewModel(private val container: AppContainer) : ViewModel() {
    val session: StateFlow<UserSession> = container.authRepository.sessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSession())

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var cooldownJob: Job? = null

    init {
        verifyBackend()
    }

    fun verifyBackend() {
        _uiState.value = _uiState.value.copy(backendStatus = "Connecting to GoScrap API...")
        viewModelScope.launch {
            container.authRepository.checkHealth()
                .onSuccess { msg ->
                    _uiState.value = _uiState.value.copy(backendStatus = "Connected: $msg")
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        backendStatus = "Backend unreachable (${err.message ?: "check internet / server"})",
                    )
                }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            container.authRepository.completeOnboarding()
        }
    }

    fun prepareSwitchEmail(email: String) {
        _uiState.value = _uiState.value.copy(
            prefillEmail = email,
            otpSentForLogin = false,
            otpSentForRegister = false,
            error = null,
            infoMessage = if (email.isNotBlank()) "Verify OTP to switch to $email" else null,
        )
    }

    fun sendLoginOtp(email: String) {
        val cleaned = email.trim()
        if (cleaned.isBlank() || !cleaned.contains("@")) {
            _uiState.value = _uiState.value.copy(error = "Enter a valid registered email address.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.sendOtp(email = cleaned, purpose = "LOGIN")
                .onSuccess { res ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        otpSentForLogin = true,
                        pendingEmail = cleaned,
                        infoMessage = res.message.ifBlank { "Verification code sent to $cleaned." },
                    )
                    startCooldown(res.resendCooldownSeconds)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not send verification code"),
                    )
                }
        }
    }

    fun verifyLoginOtp(email: String, otp: String, onSuccess: (UserRole) -> Unit) {
        val cleanedOtp = otp.trim()
        if (cleanedOtp.length != 6 || cleanedOtp.any { !it.isDigit() }) {
            _uiState.value = _uiState.value.copy(error = "Enter the 6-digit numeric OTP from your email.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.verifyOtp(
                email = email.trim(),
                otp = cleanedOtp,
                purpose = "LOGIN",
            ).onSuccess { user ->
                cooldownJob?.cancel()
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    otpSentForLogin = false,
                    pendingEmail = "",
                    prefillEmail = "",
                    otpResendSecondsLeft = 0,
                )
                onSuccess(UserRole.fromApi(user.role))
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = PbHelpers.parseErrorMessage(err, "OTP verification failed"),
                )
            }
        }
    }

    fun changeLoginEmail() {
        cooldownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            otpSentForLogin = false,
            pendingEmail = "",
            otpResendSecondsLeft = 0,
            error = null,
            infoMessage = null,
        )
    }

    fun sendRegisterOtp(
        name: String,
        email: String,
        phone: String,
        password: String,
    ) {
        val cleanedName = name.trim()
        val cleanedEmail = email.trim()
        when {
            cleanedName.length < 2 ->
                _uiState.value = _uiState.value.copy(error = "Full name must be at least 2 characters.")
            cleanedEmail.isBlank() || !cleanedEmail.contains("@") ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid email address.")
            password.isNotBlank() && password.length < 6 ->
                _uiState.value = _uiState.value.copy(error = "Optional password must be at least 6 characters.")
            else -> viewModelScope.launch {
                _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
                container.authRepository.sendOtp(
                    email = cleanedEmail,
                    purpose = "REGISTER",
                    fullName = cleanedName,
                    phone = phone.trim().ifBlank { null },
                    password = password.ifBlank { null },
                ).onSuccess { res ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        otpSentForRegister = true,
                        pendingEmail = cleanedEmail,
                        infoMessage = res.message.ifBlank { "6-digit code sent to $cleanedEmail." },
                    )
                    startCooldown(res.resendCooldownSeconds)
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Failed to send verification code"),
                    )
                }
            }
        }
    }

    fun verifyRegisterOtp(
        name: String,
        email: String,
        phone: String,
        password: String,
        otp: String,
        onSuccess: (UserRole) -> Unit,
    ) {
        val cleanedOtp = otp.trim()
        if (cleanedOtp.length != 6 || cleanedOtp.any { !it.isDigit() }) {
            _uiState.value = _uiState.value.copy(error = "Enter the 6-digit numeric OTP from your email.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.verifyOtp(
                email = email.trim(),
                otp = cleanedOtp,
                purpose = "REGISTER",
                fullName = name.trim(),
                phone = phone.trim().ifBlank { null },
                password = password.ifBlank { null },
            ).onSuccess { user ->
                cooldownJob?.cancel()
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    otpSentForRegister = false,
                    pendingEmail = "",
                    otpResendSecondsLeft = 0,
                )
                onSuccess(UserRole.fromApi(user.role))
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = PbHelpers.parseErrorMessage(err, "Registration verification failed"),
                )
            }
        }
    }

    fun changeRegisterEmail() {
        cooldownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            otpSentForRegister = false,
            pendingEmail = "",
            otpResendSecondsLeft = 0,
            error = null,
            infoMessage = null,
        )
    }

    fun login(email: String, password: String, onSuccess: (UserRole) -> Unit) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Enter your email and password.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.login(email, password)
                .onSuccess { user ->
                    _uiState.value = _uiState.value.copy(isLoading = false, prefillEmail = "")
                    onSuccess(UserRole.fromApi(user.role))
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Sign in failed"),
                    )
                }
        }
    }

    fun adminLogin(email: String, password: String, onSuccess: (UserRole) -> Unit) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Enter administrator email and password.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.adminLogin(email, password)
                .onSuccess { user ->
                    _uiState.value = _uiState.value.copy(isLoading = false, prefillEmail = "")
                    onSuccess(UserRole.fromApi(user.role))
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Administrator verification failed"),
                    )
                }
        }
    }

    private fun startCooldown(seconds: Int) {
        cooldownJob?.cancel()
        if (seconds <= 0) {
            _uiState.value = _uiState.value.copy(otpResendSecondsLeft = 0)
            return
        }
        cooldownJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                _uiState.value = _uiState.value.copy(otpResendSecondsLeft = remaining)
                delay(1000)
                remaining--
            }
            _uiState.value = _uiState.value.copy(otpResendSecondsLeft = 0)
        }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, infoMessage = null)
    }
}
