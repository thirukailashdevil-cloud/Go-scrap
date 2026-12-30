package com.zovial.goscrap.shared.validation

object AuthValidation {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val OTP_REGEX = Regex("^\\d{6}$")

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun isValidEmail(raw: String): Boolean {
        val cleaned = normalizeEmail(raw)
        return cleaned.isNotEmpty() && !cleaned.contains(' ') && EMAIL_REGEX.matches(cleaned)
    }

    fun isValidPhone(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        return digits.length in 10..15
    }

    fun isValidOtp(raw: String): Boolean = OTP_REGEX.matches(raw.trim())

    fun validateLogin(identifier: String, password: String): String? {
        val cleaned = identifier.trim()
        if (cleaned.length < 3) return "Enter your email address or GoScrap ID."
        if (password.isBlank()) return "Enter your password."
        return null
    }

    fun validateRegistration(
        fullName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
    ): String? = when {
        fullName.trim().length < 2 -> "Full name must be at least 2 characters."
        !isValidEmail(email) -> "Enter a valid email address (e.g. name@example.com)."
        !isValidPhone(phone) -> "Enter a valid 10-digit mobile number."
        password.length < 6 -> "Password must be at least 6 characters."
        password != confirmPassword -> "Password and Confirm Password do not match."
        else -> null
    }

    /**
     * Masks an Aadhaar number so raw digits are never displayed or logged.
     */
    fun maskAadhaarNumber(raw: String?): String? {
        val digits = raw.orEmpty().filter { it.isDigit() }
        if (digits.length < 4) return null
        return "XXXX-XXXX-${digits.takeLast(4)}"
    }
}
