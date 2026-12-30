package com.zovial.goscrap.shared

import com.zovial.goscrap.shared.models.UserRole
import com.zovial.goscrap.shared.validation.AuthValidation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthValidationTest {
    @Test
    fun normalizesMixedCaseAndWhitespaceEmails() {
        assertEquals("customer@gmail.com", AuthValidation.normalizeEmail("  Customer@Gmail.com  "))
        assertTrue(AuthValidation.isValidEmail(" Customer@Gmail.com "))
        assertFalse(AuthValidation.isValidEmail("not-an-email"))
        assertFalse(AuthValidation.isValidEmail("a b@gmail.com"))
    }

    @Test
    fun validatesRegistrationInputs() {
        assertNull(
            AuthValidation.validateRegistration(
                fullName = "Priya Customer",
                email = "Priya@Example.com",
                phone = "+919876543210",
                password = "Password1",
                confirmPassword = "Password1",
            ),
        )
        assertNotNull(
            AuthValidation.validateRegistration(
                fullName = "A",
                email = "priya@example.com",
                phone = "9876543210",
                password = "Password1",
                confirmPassword = "Password1",
            ),
        )
        assertNotNull(
            AuthValidation.validateRegistration(
                fullName = "Priya",
                email = "priya@example.com",
                phone = "9876543210",
                password = "Password1",
                confirmPassword = "DifferentPassword",
            ),
        )
    }

    @Test
    fun masksAadhaarAndParsesRoles() {
        assertEquals("XXXX-XXXX-9012", AuthValidation.maskAadhaarNumber("1234 5678 9012"))
        assertNull(AuthValidation.maskAadhaarNumber("12"))
        assertEquals(UserRole.CUSTOMER, UserRole.fromApi("CUSTOMER"))
        assertEquals(UserRole.PICKUP_AGENT, UserRole.fromApi("pickup_agent"))
        assertEquals(UserRole.ADMIN, UserRole.fromApi("ADMIN"))
        assertEquals(UserRole.CUSTOMER, UserRole.fromApi("UNKNOWN"))
    }

    @Test
    fun validatesSixDigitOtp() {
        assertTrue(AuthValidation.isValidOtp("123456"))
        assertTrue(AuthValidation.isValidOtp(" 654321 "))
        assertFalse(AuthValidation.isValidOtp("12345"))
        assertFalse(AuthValidation.isValidOtp("12ab56"))
    }
}
