package com.zovial.goscrap.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.remote.dto.AgentRegistrationRequestDto
import com.zovial.goscrap.data.remote.dto.AgentRegistrationStatusDto
import com.zovial.goscrap.data.remote.dto.LoginInitiateResponseDto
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
    val registrationRole: String = "CUSTOMER",
    val registrationOtpRequired: Boolean = false,
    val pendingEmail: String = "",
    val otpResendSecondsLeft: Int = 0,
    val prefillEmail: String = "",
    val agentRequestSubmitted: AgentRegistrationRequestDto? = null,
    val agentStatusResult: AgentRegistrationStatusDto? = null,
    val loginChallenge: LoginInitiateResponseDto? = null,
    val otpChallengeId: String? = null,
    val otpChallengeChannel: String? = null,
    val otpMaskedDestination: String? = null,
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
                    val otpRequired = container.authRepository.isRegistrationOtpRequired()
                    _uiState.value = _uiState.value.copy(
                        backendStatus = "Connected: $msg",
                        registrationOtpRequired = otpRequired,
                    )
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
            val isResend = _uiState.value.otpSentForLogin && _uiState.value.pendingEmail.equals(cleaned, ignoreCase = true)
            container.authRepository.sendOtp(
                email = cleaned,
                purpose = "LOGIN",
                useResendEndpoint = isResend,
            )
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

    fun initiateTwoStepLogin(identifier: String, password: String) {
        val cleaned = identifier.trim()
        if (cleaned.length < 3 || password.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Enter your GoScrap ID or email and password.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.initiateLogin(cleaned, password)
                .onSuccess { challenge ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        loginChallenge = challenge,
                        otpChallengeId = null,
                        otpChallengeChannel = null,
                        otpMaskedDestination = null,
                        infoMessage = "Credentials verified. Choose how to receive your OTP.",
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Invalid credentials"),
                    )
                }
        }
    }

    fun sendLoginOtpChallenge(channel: String) {
        val challenge = _uiState.value.loginChallenge ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.sendOtpChallenge(
                channel = channel,
                purpose = "LOGIN",
                challengeToken = challenge.challengeToken,
            ).onSuccess { sent ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    otpChallengeId = sent.challengeId,
                    otpChallengeChannel = sent.channel,
                    otpMaskedDestination = sent.maskedDestination,
                    infoMessage = sent.message.ifBlank {
                        if (channel == "PHONE") {
                            "OTP sent successfully to your registered mobile number."
                        } else {
                            "Verification code sent to your registered email address."
                        }
                    },
                )
                startCooldown(sent.resendCooldownSeconds)
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = PbHelpers.parseErrorMessage(err, "Unable to send OTP. Please try again later."),
                )
            }
        }
    }

    fun verifyLoginOtpChallenge(otp: String, onSuccess: (UserRole) -> Unit) {
        val challengeId = _uiState.value.otpChallengeId ?: return
        val cleaned = otp.trim()
        if (cleaned.length != 6 || cleaned.any { !it.isDigit() }) {
            _uiState.value = _uiState.value.copy(error = "Enter the 6-digit verification code.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.verifyLoginOtpChallenge(challengeId, cleaned)
                .onSuccess { user ->
                    cooldownJob?.cancel()
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        loginChallenge = null,
                        otpChallengeId = null,
                        otpChallengeChannel = null,
                        otpMaskedDestination = null,
                        otpResendSecondsLeft = 0,
                        prefillEmail = "",
                    )
                    onSuccess(UserRole.fromApi(user.role))
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Incorrect OTP. Please try again."),
                    )
                }
        }
    }

    fun resetLoginChallenge() {
        cooldownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            loginChallenge = null,
            otpChallengeId = null,
            otpChallengeChannel = null,
            otpMaskedDestination = null,
            otpResendSecondsLeft = 0,
            error = null,
            infoMessage = null,
        )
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

    fun setRegistrationRole(role: String) {
        if (_uiState.value.registrationRole == role) return
        cooldownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            registrationRole = role,
            otpSentForRegister = false,
            pendingEmail = "",
            otpResendSecondsLeft = 0,
            agentRequestSubmitted = null,
            agentStatusResult = null,
            error = null,
            infoMessage = null,
        )
    }

    fun submitDirectRegistration(
        role: String,
        name: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
        applicationDetails: String,
        onCustomerSuccess: (UserRole) -> Unit,
    ) {
        val cleanedName = name.trim()
        val cleanedEmail = email.trim()
        val cleanedPhone = phone.trim()
        val phoneDigits = cleanedPhone.filter { it.isDigit() }
        when {
            cleanedName.length < 2 ->
                _uiState.value = _uiState.value.copy(error = "Full name must be at least 2 characters.")
            cleanedEmail.isBlank() || !cleanedEmail.contains("@") ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid email address.")
            phoneDigits.length < 10 ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid 10-digit mobile number.")
            password.length < 6 ->
                _uiState.value = _uiState.value.copy(error = "Password must be at least 6 characters.")
            password != confirmPassword ->
                _uiState.value = _uiState.value.copy(error = "Password and Confirm Password do not match.")
            else -> viewModelScope.launch {
                _uiState.value = _uiState.value.copy(
                    isLoading = true,
                    error = null,
                    infoMessage = null,
                    agentRequestSubmitted = null,
                )
                if (role == "PICKUP_AGENT") {
                    container.authRepository.submitAgentRequestWithoutOtp(
                        fullName = cleanedName,
                        email = cleanedEmail,
                        phone = cleanedPhone,
                        password = password,
                        confirmPassword = confirmPassword,
                        applicationDetails = applicationDetails,
                    ).onSuccess { req ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            agentRequestSubmitted = req,
                            infoMessage = "Application submitted (${req.status}). Your Agent registration is awaiting Admin approval.",
                        )
                    }.onFailure { err ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            error = PbHelpers.parseErrorMessage(err, "Agent application submission failed"),
                        )
                    }
                } else {
                    container.authRepository.register(
                        name = cleanedName,
                        email = cleanedEmail,
                        phone = cleanedPhone,
                        password = password,
                        confirmPassword = confirmPassword,
                    ).onSuccess { res ->
                        if (res.requiresOtpVerification) {
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                registrationOtpRequired = true,
                                otpSentForRegister = true,
                                pendingEmail = cleanedEmail,
                                infoMessage = res.message.ifBlank { "6-digit code sent to $cleanedEmail." },
                            )
                            startCooldown(res.resendCooldownSeconds)
                        } else {
                            _uiState.value = _uiState.value.copy(isLoading = false)
                            onCustomerSuccess(UserRole.fromApi(res.user.role))
                        }
                    }.onFailure { err ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            error = PbHelpers.parseErrorMessage(err, "Customer registration failed"),
                        )
                    }
                }
            }
        }
    }

    fun sendRegisterOtp(
        role: String,
        name: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
    ) {
        val cleanedName = name.trim()
        val cleanedEmail = email.trim()
        val cleanedPhone = phone.trim()
        val phoneDigits = cleanedPhone.filter { it.isDigit() }
        when {
            cleanedName.length < 2 ->
                _uiState.value = _uiState.value.copy(error = "Full name must be at least 2 characters.")
            cleanedEmail.isBlank() || !cleanedEmail.contains("@") ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid email address.")
            phoneDigits.length < 10 ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid 10-digit mobile number.")
            password.length < 6 ->
                _uiState.value = _uiState.value.copy(error = "Password must be at least 6 characters.")
            password != confirmPassword ->
                _uiState.value = _uiState.value.copy(error = "Password and Confirm Password do not match.")
            else -> viewModelScope.launch {
                _uiState.value = _uiState.value.copy(
                    isLoading = true,
                    error = null,
                    infoMessage = null,
                    agentRequestSubmitted = null,
                )
                val otpPurpose = if (role == "PICKUP_AGENT") "AGENT_REGISTER" else "REGISTER"
                val isResend = _uiState.value.otpSentForRegister && _uiState.value.pendingEmail.equals(cleanedEmail, ignoreCase = true)
                container.authRepository.sendOtp(
                    email = cleanedEmail,
                    purpose = otpPurpose,
                    fullName = cleanedName,
                    phone = cleanedPhone,
                    password = password,
                    confirmPassword = confirmPassword,
                    useResendEndpoint = isResend,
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
        role: String,
        name: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
        applicationDetails: String,
        otp: String,
        onCustomerSuccess: (UserRole) -> Unit,
    ) {
        val cleanedOtp = otp.trim()
        if (cleanedOtp.length != 6 || cleanedOtp.any { !it.isDigit() }) {
            _uiState.value = _uiState.value.copy(error = "Enter the 6-digit numeric OTP from your email.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            if (role == "PICKUP_AGENT") {
                container.authRepository.verifyAgentAndSubmitRequest(
                    fullName = name.trim(),
                    email = email.trim(),
                    phone = phone.trim(),
                    password = password,
                    confirmPassword = confirmPassword,
                    applicationDetails = applicationDetails,
                    otp = cleanedOtp,
                ).onSuccess { req ->
                    cooldownJob?.cancel()
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        otpSentForRegister = false,
                        pendingEmail = "",
                        otpResendSecondsLeft = 0,
                        agentRequestSubmitted = req,
                        infoMessage = "Application submitted (${req.status}). Your Agent registration is awaiting Admin approval.",
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Agent application submission failed"),
                    )
                }
            } else {
                container.authRepository.verifyOtp(
                    email = email.trim(),
                    otp = cleanedOtp,
                    purpose = "REGISTER",
                    fullName = name.trim(),
                    phone = phone.trim(),
                    password = password,
                    confirmPassword = confirmPassword,
                ).onSuccess { user ->
                    cooldownJob?.cancel()
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        otpSentForRegister = false,
                        pendingEmail = "",
                        otpResendSecondsLeft = 0,
                    )
                    onCustomerSuccess(UserRole.fromApi(user.role))
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Registration verification failed"),
                    )
                }
            }
        }
    }

    fun checkAgentStatus(email: String) {
        val cleaned = email.trim()
        if (cleaned.isBlank() || !cleaned.contains("@")) {
            _uiState.value = _uiState.value.copy(error = "Enter your registered application email.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            container.authRepository.checkAgentRegistrationStatus(cleaned)
                .onSuccess { status ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        agentStatusResult = status,
                        infoMessage = status.message,
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not fetch application status"),
                    )
                }
        }
    }

    fun resetRegisterState() {
        cooldownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            otpSentForRegister = false,
            pendingEmail = "",
            otpResendSecondsLeft = 0,
            agentRequestSubmitted = null,
            agentStatusResult = null,
            error = null,
            infoMessage = null,
        )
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

    fun adminLogin(usernameOrEmail: String, password: String, onSuccess: (UserRole) -> Unit) {
        if (usernameOrEmail.isBlank() || password.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Enter administrator username and password.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.adminLogin(usernameOrEmail, password)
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
