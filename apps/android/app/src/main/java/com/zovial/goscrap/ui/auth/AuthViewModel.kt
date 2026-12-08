package com.zovial.goscrap.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.UserSession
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
    val backendStatus: String = "Checking zovial.in...",
)

class AuthViewModel(private val container: AppContainer) : ViewModel() {
    val session: StateFlow<UserSession> = container.authRepository.sessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSession())

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        verifyBackend()
    }

    fun verifyBackend() {
        viewModelScope.launch {
            container.authRepository.checkHealth()
                .onSuccess { msg ->
                    _uiState.value = _uiState.value.copy(backendStatus = "Connected: zovial.in ($msg)")
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(backendStatus = "Offline / unreachable: ${err.message}")
                }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            container.authRepository.completeOnboarding()
        }
    }

    fun login(email: String, password: String, onSuccess: () -> Unit) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Enter your email and password.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.login(email, password)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    onSuccess()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Sign in failed"),
                    )
                }
        }
    }

    fun register(
        name: String,
        email: String,
        phone: String,
        city: String,
        password: String,
        confirmPassword: String,
        onSuccess: () -> Unit,
    ) {
        when {
            name.isBlank() -> _uiState.value = _uiState.value.copy(error = "Full name is required.")
            email.isBlank() || !email.contains("@") ->
                _uiState.value = _uiState.value.copy(error = "Enter a valid email address.")
            password.length < 8 ->
                _uiState.value = _uiState.value.copy(error = "Password must be at least 8 characters.")
            password != confirmPassword ->
                _uiState.value = _uiState.value.copy(error = "Passwords do not match.")
            else -> viewModelScope.launch {
                _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
                container.authRepository.register(name, email, phone, city, password)
                    .onSuccess {
                        _uiState.value = _uiState.value.copy(isLoading = false)
                        onSuccess()
                    }
                    .onFailure { err ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            error = PbHelpers.parseErrorMessage(err, "Registration failed"),
                        )
                    }
            }
        }
    }

    fun requestPasswordReset(email: String) {
        if (email.isBlank() || !email.contains("@")) {
            _uiState.value = _uiState.value.copy(error = "Enter your account email first.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, infoMessage = null)
            container.authRepository.requestPasswordReset(email)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        infoMessage = "If an account exists for $email, a reset link was sent.",
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not send reset email"),
                    )
                }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, infoMessage = null)
    }
}
