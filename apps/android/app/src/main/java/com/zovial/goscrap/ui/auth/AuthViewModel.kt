package com.zovial.goscrap.ui.auth

import android.net.Uri
import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.remote.dto.AgentRegistrationRequestDto
import com.zovial.goscrap.data.remote.dto.AgentRegistrationStatusDto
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
    val isUploadingDoc: Boolean = false,
    val error: String? = null,
    val errorCode: String? = null,
    val infoMessage: String? = null,
    val showLoginCtaFromRegister: Boolean = false,
    val lastRegisterEmail: String = "",
    val otpSentForLogin: Boolean = false,
    val otpSentForRegister: Boolean = false,
    val registrationRole: String = "CUSTOMER",
    val registrationOtpRequired: Boolean = false,
    val pendingEmail: String = "",
    val otpResendSecondsLeft: Int = 0,
    val prefillEmail: String = "",
    val forgotPasswordStep: Int = 0, // 0=idle, 1=code sent, 2=reset success
    val forgotPasswordEmail: String = "",
    val forgotPasswordMessage: String? = null,
    val forgotPasswordError: String? = null,
    val agentProfilePhotoKey: String? = null,
    val agentAadhaarDocKey: String? = null,
    val agentPanDocKey: String? = null,
    val agentDlDocKey: String? = null,
    val agentDocUploadStatus: String? = null,
    val agentRequestSubmitted: AgentRegistrationRequestDto? = null,
    val agentStatusResult: AgentRegistrationStatusDto? = null,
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
        viewModelScope.launch {
            val otpRequired = container.authRepository.isRegistrationOtpRequired()
            _uiState.value = _uiState.value.copy(registrationOtpRequired = otpRequired)
        }
    }

    fun resetForgotPassword() {
        _uiState.value = _uiState.value.copy(
            forgotPasswordStep = 0,
            forgotPasswordEmail = "",
            forgotPasswordMessage = null,
            forgotPasswordError = null,
        )
    }

    fun sendForgotPasswordCode(email: String) {
        val cleaned = email.trim()
        if (!isValidEmail(cleaned)) {
            _uiState.value = _uiState.value.copy(forgotPasswordError = "Enter a valid email address.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, forgotPasswordError = null, forgotPasswordMessage = null)
            container.authRepository.forgotPassword(cleaned)
                .onSuccess { res ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        forgotPasswordStep = 1,
                        forgotPasswordEmail = cleaned,
                        forgotPasswordMessage = res.message.ifBlank { "Reset code sent to $cleaned." },
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        forgotPasswordError = PbHelpers.parseErrorMessage(err, "Could not send reset code."),
                    )
                }
        }
    }

    fun submitPasswordReset(email: String, code: String, newPassword: String, confirmPassword: String) {
        val cleanedEmail = email.trim()
        val cleanedCode = code.trim()
        when {
            !isValidEmail(cleanedEmail) ->
                _uiState.value = _uiState.value.copy(forgotPasswordError = "Enter a valid email address.")
            cleanedCode.length != 6 || cleanedCode.any { !it.isDigit() } ->
                _uiState.value = _uiState.value.copy(forgotPasswordError = "Enter the 6-digit numeric reset code.")
            newPassword.length < 6 ->
                _uiState.value = _uiState.value.copy(forgotPasswordError = "New password must be at least 6 characters.")
            newPassword != confirmPassword ->
                _uiState.value = _uiState.value.copy(forgotPasswordError = "Passwords do not match.")
            else -> viewModelScope.launch {
                _uiState.value = _uiState.value.copy(isLoading = true, forgotPasswordError = null, forgotPasswordMessage = null)
                container.authRepository.resetPassword(cleanedEmail, cleanedCode, newPassword, confirmPassword)
                    .onSuccess { res ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            forgotPasswordStep = 2,
                            forgotPasswordMessage = res.message.ifBlank { "Password reset successfully. Sign in with your new password." },
                        )
                    }
                    .onFailure { err ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            forgotPasswordError = PbHelpers.parseErrorMessage(err, "Password reset failed."),
                        )
                    }
            }
        }
    }

    fun uploadAgentDocument(uri: Uri, docType: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isUploadingDoc = true,
                error = null,
                agentDocUploadStatus = "Uploading ${docType.replace('_', ' ')}...",
            )
            container.authRepository.uploadAgentDocument(uri, docType)
                .onSuccess { res ->
                    val current = _uiState.value
                    _uiState.value = when (docType) {
                        "profile" -> current.copy(isUploadingDoc = false, agentProfilePhotoKey = res.storageKey, agentDocUploadStatus = "Profile photo uploaded.")
                        "aadhaar" -> current.copy(isUploadingDoc = false, agentAadhaarDocKey = res.storageKey, agentDocUploadStatus = "Aadhaar document uploaded securely.")
                        "pan" -> current.copy(isUploadingDoc = false, agentPanDocKey = res.storageKey, agentDocUploadStatus = "PAN document uploaded securely.")
                        "driving_license" -> current.copy(isUploadingDoc = false, agentDlDocKey = res.storageKey, agentDocUploadStatus = "Driving licence uploaded securely.")
                        else -> current.copy(isUploadingDoc = false, agentDocUploadStatus = "Document uploaded.")
                    }
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isUploadingDoc = false,
                        agentDocUploadStatus = null,
                        error = PbHelpers.parseErrorMessage(err, "Document upload failed."),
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
        val normalized = normalizeEmail(email)
        cooldownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            prefillEmail = normalized,
            otpSentForLogin = false,
            otpSentForRegister = false,
            otpResendSecondsLeft = 0,
            error = null,
            errorCode = null,
            showLoginCtaFromRegister = false,
            lastRegisterEmail = "",
            infoMessage = if (normalized.isNotBlank()) "Verify OTP to sign in to $normalized" else null,
        )
    }

    fun goToLoginWithEmail(email: String) {
        val normalized = normalizeEmail(email)
        cooldownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            prefillEmail = normalized,
            otpSentForLogin = false,
            otpSentForRegister = false,
            otpResendSecondsLeft = 0,
            agentRequestSubmitted = null,
            agentStatusResult = null,
            error = null,
            errorCode = null,
            showLoginCtaFromRegister = false,
            lastRegisterEmail = "",
            infoMessage = if (normalized.isNotBlank()) "Sign in to your existing account ($normalized)." else null,
        )
    }

    private fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    private fun isValidEmail(raw: String): Boolean {
        val cleaned = normalizeEmail(raw)
        return cleaned.isNotBlank() &&
            !cleaned.contains(' ') &&
            Patterns.EMAIL_ADDRESS.matcher(cleaned).matches()
    }

    fun sendLoginOtp(email: String) {
        val cleaned = normalizeEmail(email)
        if (!isValidEmail(cleaned)) {
            _uiState.value = _uiState.value.copy(
                error = "Enter a valid email address (e.g. name@example.com).",
                errorCode = "INVALID_EMAIL",
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
                errorCode = null,
                infoMessage = null,
                showLoginCtaFromRegister = false,
            )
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
                    val apiErr = PbHelpers.parseApiError(err, "Could not send verification code")
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorCode = apiErr.code,
                        error = apiErr.message,
                    )
                }
        }
    }

    fun verifyLoginOtp(email: String, otp: String, onSuccess: (UserRole) -> Unit) {
        val cleanedEmail = normalizeEmail(email)
        val cleanedOtp = otp.trim()
        if (cleanedOtp.length != 6 || cleanedOtp.any { !it.isDigit() }) {
            _uiState.value = _uiState.value.copy(error = "Enter the 6-digit numeric OTP from your email.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, errorCode = null, infoMessage = null)
            container.authRepository.verifyOtp(
                email = cleanedEmail,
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
                    error = null,
                    errorCode = null,
                    showLoginCtaFromRegister = false,
                )
                onSuccess(UserRole.fromApi(user.role))
            }.onFailure { err ->
                val apiErr = PbHelpers.parseApiError(err, "OTP verification failed")
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorCode = apiErr.code,
                    error = apiErr.message,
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
        dateOfBirth: String = "",
        currentAddress: String = "",
        aadhaarAddress: String = "",
        aadhaarNumber: String = "",
        vehicleInfo: String = "",
        onCustomerSuccess: (UserRole) -> Unit,
    ) {
        val cleanedName = name.trim()
        val cleanedEmail = normalizeEmail(email)
        val cleanedPhone = phone.trim()
        val phoneDigits = cleanedPhone.filter { it.isDigit() }
        val st = _uiState.value
        when {
            cleanedName.length < 2 ->
                _uiState.value = _uiState.value.copy(error = "Full name must be at least 2 characters.")
            !isValidEmail(cleanedEmail) ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid email address (e.g. name@example.com).")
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
                        dateOfBirth = dateOfBirth,
                        currentAddress = currentAddress,
                        aadhaarAddress = aadhaarAddress,
                        aadhaarNumber = aadhaarNumber,
                        vehicleInfo = vehicleInfo,
                        profilePhotoKey = st.agentProfilePhotoKey,
                        aadhaarDocKey = st.agentAadhaarDocKey,
                        panDocKey = st.agentPanDocKey,
                        drivingLicenseDocKey = st.agentDlDocKey,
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
                        val apiErr = PbHelpers.parseApiError(err, "Customer registration failed")
                        val isAlreadyReg = apiErr.code == "EMAIL_ALREADY_REGISTERED" || apiErr.statusCode == 409
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            errorCode = apiErr.code,
                            error = if (isAlreadyReg) {
                                "This email address is already registered. Please log in to your existing account."
                            } else {
                                apiErr.message
                            },
                            showLoginCtaFromRegister = isAlreadyReg,
                            lastRegisterEmail = if (isAlreadyReg) cleanedEmail else "",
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
        val cleanedEmail = normalizeEmail(email)
        val cleanedPhone = phone.trim()
        val phoneDigits = cleanedPhone.filter { it.isDigit() }
        when {
            cleanedName.length < 2 ->
                _uiState.value = _uiState.value.copy(error = "Full name must be at least 2 characters.")
            !isValidEmail(cleanedEmail) ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid email address (e.g. name@example.com).")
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
                    val apiErr = PbHelpers.parseApiError(err, "Failed to send verification code")
                    val isAlreadyReg = apiErr.code == "EMAIL_ALREADY_REGISTERED" || apiErr.statusCode == 409
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorCode = apiErr.code,
                        error = if (isAlreadyReg) {
                            "This email address is already registered. Please log in to your existing account."
                        } else {
                            apiErr.message
                        },
                        showLoginCtaFromRegister = isAlreadyReg,
                        lastRegisterEmail = if (isAlreadyReg) cleanedEmail else "",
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
        dateOfBirth: String = "",
        currentAddress: String = "",
        aadhaarAddress: String = "",
        aadhaarNumber: String = "",
        vehicleInfo: String = "",
        onCustomerSuccess: (UserRole) -> Unit,
    ) {
        val cleanedOtp = otp.trim()
        if (cleanedOtp.length != 6 || cleanedOtp.any { !it.isDigit() }) {
            _uiState.value = _uiState.value.copy(error = "Enter the 6-digit numeric OTP from your email.")
            return
        }
        val st = _uiState.value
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
                    dateOfBirth = dateOfBirth,
                    currentAddress = currentAddress,
                    aadhaarAddress = aadhaarAddress,
                    aadhaarNumber = aadhaarNumber,
                    vehicleInfo = vehicleInfo,
                    profilePhotoKey = st.agentProfilePhotoKey,
                    aadhaarDocKey = st.agentAadhaarDocKey,
                    panDocKey = st.agentPanDocKey,
                    drivingLicenseDocKey = st.agentDlDocKey,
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
                    email = normalizeEmail(email),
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
                        error = null,
                        errorCode = null,
                        showLoginCtaFromRegister = false,
                    )
                    onCustomerSuccess(UserRole.fromApi(user.role))
                }.onFailure { err ->
                    val apiErr = PbHelpers.parseApiError(err, "Registration verification failed")
                    val isAlreadyReg = apiErr.code == "EMAIL_ALREADY_REGISTERED" || apiErr.statusCode == 409
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorCode = apiErr.code,
                        error = if (isAlreadyReg) {
                            "This email address is already registered. Please log in to your existing account."
                        } else {
                            apiErr.message
                        },
                        showLoginCtaFromRegister = isAlreadyReg,
                        lastRegisterEmail = if (isAlreadyReg) normalizeEmail(email) else "",
                    )
                }
            }
        }
    }

    fun checkAgentStatus(email: String) {
        val cleaned = normalizeEmail(email)
        if (!isValidEmail(cleaned)) {
            _uiState.value = _uiState.value.copy(error = "Enter a valid registered application email.")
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
            agentProfilePhotoKey = null,
            agentAadhaarDocKey = null,
            agentPanDocKey = null,
            agentDlDocKey = null,
            agentDocUploadStatus = null,
            agentRequestSubmitted = null,
            agentStatusResult = null,
            error = null,
            errorCode = null,
            showLoginCtaFromRegister = false,
            lastRegisterEmail = "",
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
        _uiState.value = _uiState.value.copy(error = null, errorCode = null, showLoginCtaFromRegister = false)
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, errorCode = null, infoMessage = null, showLoginCtaFromRegister = false)
    }
}
