import SwiftUI
import UIKit
import GoScrapShared

struct AuthRootView: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @State private var email = ""
    @State private var password = ""
    @State private var otp = ""
    @State private var useOtpMode = true
    @State private var otpSent = false
    @State private var showRegisterCustomer = false
    @State private var showRegisterAgent = false
    @State private var showAdminLogin = false
    @State private var showForgotPassword = false
    @State private var showPassword = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    Spacer(minLength: 24)
                    Image(systemName: "leaf.circle.fill")
                        .font(.system(size: 64))
                        .foregroundColor(GoScrapTheme.ecoGreen)
                    Text("GO SCRAP")
                        .font(.caption.weight(.bold))
                        .tracking(2)
                        .foregroundColor(GoScrapTheme.ecoGreen)
                    Text("Welcome Back!")
                        .font(.largeTitle.weight(.bold))
                    Text("Sign in to continue to GoScrap")
                        .font(.subheadline)
                        .foregroundColor(.secondary)

                    Picker("Sign In Mode", selection: $useOtpMode) {
                        Text("Email OTP").tag(true)
                        Text("Password").tag(false)
                    }
                    .pickerStyle(.segmented)
                    .padding(.top, 8)
                    .onChange(of: useOtpMode) { _ in
                        otpSent = false
                        appState.clearMessages()
                    }

                    TextField(useOtpMode ? "Email address" : "Email or GoScrap ID", text: $email)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .keyboardType(.emailAddress)
                        .padding()
                        .background(Color(.secondarySystemBackground))
                        .cornerRadius(14)
                        .disabled(useOtpMode && otpSent)

                    if useOtpMode && otpSent {
                        TextField("6-digit Email OTP", text: $otp)
                            .keyboardType(.numberPad)
                            .padding()
                            .background(Color(.secondarySystemBackground))
                            .cornerRadius(14)
                        HStack {
                            Button("Change Email") { otpSent = false; otp = "" }
                            Spacer()
                            Button("Resend OTP") { Task { await sendLoginOtp(resend: true) } }
                        }
                        .font(.footnote)
                        .foregroundColor(GoScrapTheme.ecoGreen)
                    } else if !useOtpMode {
                        HStack {
                            Group {
                                if showPassword {
                                    TextField("Password", text: $password)
                                } else {
                                    SecureField("Password", text: $password)
                                }
                            }
                            Button { showPassword.toggle() } label: {
                                Image(systemName: showPassword ? "eye.slash" : "eye")
                                    .foregroundColor(.secondary)
                            }
                        }
                        .padding()
                        .background(Color(.secondarySystemBackground))
                        .cornerRadius(14)
                    }

                    if let err = appState.errorMessage {
                        Text(err)
                            .font(.footnote)
                            .foregroundColor(GoScrapTheme.errorCoral)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(12)
                            .background(GoScrapTheme.errorCoral.opacity(0.12))
                            .cornerRadius(10)
                    }
                    if let info = appState.infoMessage {
                        Text(info)
                            .font(.footnote)
                            .foregroundColor(GoScrapTheme.ecoGreen)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(12)
                            .background(GoScrapTheme.ecoGreen.opacity(0.12))
                            .cornerRadius(10)
                    }

                    Button {
                        Task {
                            if useOtpMode && !otpSent {
                                await sendLoginOtp(resend: false)
                            } else if useOtpMode && otpSent {
                                await verifyLoginOtp()
                            } else {
                                await loginWithPassword()
                            }
                        }
                    } label: {
                        if appState.isLoading {
                            ProgressView().tint(.white).frame(maxWidth: .infinity).padding()
                        } else {
                            Text(useOtpMode ? (otpSent ? "VERIFY & SIGN IN" : "SEND LOGIN OTP") : "SIGN IN")
                                .font(.headline)
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .padding()
                        }
                    }
                    .background(GoScrapTheme.ecoGreen)
                    .cornerRadius(16)
                    .disabled(appState.isLoading)

                    HStack {
                        Spacer()
                        Button("Forgot Password?") { showForgotPassword = true }
                            .font(.footnote.weight(.medium))
                            .foregroundColor(GoScrapTheme.ecoGreen)
                    }

                    Button { showRegisterCustomer = true } label: {
                        Label("Create New Customer Account", systemImage: "person.badge.plus")
                            .frame(maxWidth: .infinity)
                            .padding()
                            .background(Color(.secondarySystemBackground))
                            .cornerRadius(14)
                    }

                    Button { showRegisterAgent = true } label: {
                        Label("Register as Pickup Agent", systemImage: "bicycle")
                            .frame(maxWidth: .infinity)
                            .padding()
                            .background(Color(.secondarySystemBackground))
                            .cornerRadius(14)
                    }

                    Button("Admin Login (Restricted)") { showAdminLogin = true }
                        .font(.footnote)
                        .foregroundColor(.secondary)
                        .padding(.top, 8)
                }
                .padding(24)
            }
            .sheet(isPresented: $showRegisterCustomer) {
                CustomerRegisterSheet(prefillEmail: $email, useOtpMode: $useOtpMode)
            }
            .sheet(isPresented: $showRegisterAgent) {
                AgentRegisterSheet()
            }
            .sheet(isPresented: $showAdminLogin) {
                AdminLoginSheet()
            }
            .sheet(isPresented: $showForgotPassword) {
                ForgotPasswordSheet(initialEmail: email)
            }
        }
    }

    private func sendLoginOtp(resend: Bool) async {
        let normalized = AuthValidation.shared.normalizeEmail(raw: email)
        guard AuthValidation.shared.isValidEmail(raw: normalized) else {
            appState.errorMessage = "Enter a valid email address."
            return
        }
        appState.isLoading = true
        appState.clearMessages()
        defer { appState.isLoading = false }
        do {
            let res = try await appState.sdk.auth.sendOtp(
                email: normalized,
                purpose: "LOGIN",
                fullName: nil,
                phone: nil,
                password: nil,
                confirmPassword: nil,
                resend: resend
            )
            otpSent = true
            appState.infoMessage = res.message
        } catch {
            let parsed = appState.extractError(error)
            appState.errorCode = parsed.code
            appState.errorMessage = parsed.message
        }
    }

    private func verifyLoginOtp() async {
        guard AuthValidation.shared.isValidOtp(raw: otp) else {
            appState.errorMessage = "Enter the 6-digit numeric OTP."
            return
        }
        appState.isLoading = true
        appState.clearMessages()
        defer { appState.isLoading = false }
        do {
            let session = try await appState.sdk.auth.verifyOtp(
                email: AuthValidation.shared.normalizeEmail(raw: email),
                otp: otp,
                purpose: "LOGIN",
                fullName: nil,
                phone: nil,
                password: nil,
                confirmPassword: nil,
                fcmToken: PushNotificationManager.shared.fcmToken,
                deviceName: UIDevice.current.name,
                platform: "ios"
            )
            appState.session = session
        } catch {
            appState.errorMessage = appState.extractError(error).message
        }
    }

    private func loginWithPassword() async {
        if let validationErr = AuthValidation.shared.validateLogin(identifier: email, password: password) {
            appState.errorMessage = validationErr
            return
        }
        appState.isLoading = true
        appState.clearMessages()
        defer { appState.isLoading = false }
        do {
            let session = try await appState.sdk.auth.login(
                identifier: email,
                password: password,
                deviceName: UIDevice.current.name,
                fcmToken: PushNotificationManager.shared.fcmToken
            )
            appState.session = session
        } catch {
            appState.errorMessage = appState.extractError(error).message
        }
    }
}

struct CustomerRegisterSheet: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @Environment(\.dismiss) private var dismiss
    @Binding var prefillEmail: String
    @Binding var useOtpMode: Bool

    @State private var fullName = ""
    @State private var email = ""
    @State private var phone = ""
    @State private var password = ""
    @State private var confirmPassword = ""
    @State private var otp = ""
    @State private var otpSent = false
    @State private var showLoginRedirect = false
    @State private var localError: String?

    var body: some View {
        NavigationStack {
            Form {
                if !otpSent {
                    Section("Account Details") {
                        TextField("Full name", text: $fullName)
                        TextField("Email address", text: $email)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.emailAddress)
                        TextField("Mobile number", text: $phone)
                            .keyboardType(.phonePad)
                        SecureField("Password (min 6 chars)", text: $password)
                        SecureField("Confirm password", text: $confirmPassword)
                    }
                } else {
                    Section("Verify Email OTP") {
                        Text("Enter the 6-digit code sent to \(AuthValidation.shared.normalizeEmail(raw: email)).")
                            .font(.footnote)
                            .foregroundColor(.secondary)
                        TextField("6-digit OTP", text: $otp).keyboardType(.numberPad)
                    }
                }
                if let localError {
                    Section {
                        Text(localError).foregroundColor(GoScrapTheme.errorCoral)
                        if showLoginRedirect {
                            Button("Log In to Existing Account") {
                                prefillEmail = AuthValidation.shared.normalizeEmail(raw: email)
                                useOtpMode = true
                                dismiss()
                            }
                            .foregroundColor(GoScrapTheme.ecoGreen)
                        }
                    }
                }
                Section {
                    Button(otpSent ? "Verify & Create Account" : (appState.registrationOtpRequired ? "Send Verification OTP" : "Create Customer Account")) {
                        Task { await submit() }
                    }
                    .foregroundColor(GoScrapTheme.ecoGreen)
                }
            }
            .navigationTitle("Create Customer Account")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }

    private func submit() async {
        localError = nil
        showLoginRedirect = false
        let normalized = AuthValidation.shared.normalizeEmail(raw: email)
        if !otpSent {
            if let err = AuthValidation.shared.validateRegistration(
                fullName: fullName, email: normalized, phone: phone,
                password: password, confirmPassword: confirmPassword
            ) {
                localError = err
                return
            }
            do {
                let res = try await appState.sdk.auth.register(
                    fullName: fullName, email: normalized, phone: phone,
                    password: password, confirmPassword: confirmPassword,
                    deviceName: UIDevice.current.name,
                    fcmToken: PushNotificationManager.shared.fcmToken
                )
                if res.requiresOtpVerification {
                    otpSent = true
                } else {
                    appState.session = appState.sdk.auth.currentSession()
                    dismiss()
                }
            } catch {
                let parsed = appState.extractError(error)
                if parsed.code == "EMAIL_ALREADY_REGISTERED" {
                    localError = "This email address is already registered. Please log in to your existing account."
                    showLoginRedirect = true
                } else {
                    localError = parsed.message
                }
            }
        } else {
            do {
                let session = try await appState.sdk.auth.verifyOtp(
                    email: normalized, otp: otp, purpose: "REGISTER",
                    fullName: fullName, phone: phone,
                    password: password, confirmPassword: confirmPassword,
                    fcmToken: PushNotificationManager.shared.fcmToken,
                    deviceName: UIDevice.current.name, platform: "ios"
                )
                appState.session = session
                dismiss()
            } catch {
                localError = appState.extractError(error).message
            }
        }
    }
}

struct AgentRegisterSheet: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @Environment(\.dismiss) private var dismiss

    @State private var fullName = ""
    @State private var email = ""
    @State private var phone = ""
    @State private var dateOfBirth = ""
    @State private var currentAddress = ""
    @State private var aadhaarAddress = ""
    @State private var aadhaarNumber = ""
    @State private var vehicleInfo = ""
    @State private var password = ""
    @State private var confirmPassword = ""
    @State private var submittedStatus: String?
    @State private var errorMsg: String?

    var body: some View {
        NavigationStack {
            Form {
                if let submittedStatus {
                    Section("Application Submitted") {
                        Text("Status: \(submittedStatus)").font(.headline).foregroundColor(GoScrapTheme.warningAmber)
                        Text("Your Agent account will be created only after Administrator approval.")
                            .font(.footnote).foregroundColor(.secondary)
                    }
                } else {
                    Section("Personal Details") {
                        TextField("Full name", text: $fullName)
                        TextField("Date of Birth (YYYY-MM-DD)", text: $dateOfBirth)
                        TextField("Email address", text: $email).textInputAutocapitalization(.never).keyboardType(.emailAddress)
                        TextField("Mobile number", text: $phone).keyboardType(.phonePad)
                        TextField("Current Residential Address", text: $currentAddress)
                        TextField("Address as on Aadhaar", text: $aadhaarAddress)
                        TextField("Aadhaar Number (stored masked)", text: $aadhaarNumber).keyboardType(.numberPad)
                        TextField("Vehicle Info / Service Zone", text: $vehicleInfo)
                        SecureField("Password (min 6 chars)", text: $password)
                        SecureField("Confirm password", text: $confirmPassword)
                    }
                    if let errorMsg {
                        Section { Text(errorMsg).foregroundColor(GoScrapTheme.errorCoral) }
                    }
                    Section {
                        Button("Submit Agent Application") { Task { await submit() } }
                            .foregroundColor(GoScrapTheme.ecoGreen)
                    }
                }
            }
            .navigationTitle("Agent Application")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }

    private func submit() async {
        errorMsg = nil
        if let err = AuthValidation.shared.validateRegistration(
            fullName: fullName, email: email, phone: phone,
            password: password, confirmPassword: confirmPassword
        ) {
            errorMsg = err
            return
        }
        do {
            let req = CreateAgentRequestDto(
                fullName: fullName, email: email, phone: phone,
                password: password, confirmPassword: confirmPassword,
                dateOfBirth: dateOfBirth.isEmpty ? nil : dateOfBirth,
                addressLine1: currentAddress.isEmpty ? nil : currentAddress,
                currentAddress: currentAddress.isEmpty ? nil : currentAddress,
                aadhaarAddress: aadhaarAddress.isEmpty ? nil : aadhaarAddress,
                aadhaarNumber: aadhaarNumber.isEmpty ? nil : aadhaarNumber,
                vehicleInfo: vehicleInfo.isEmpty ? nil : vehicleInfo,
                profilePhotoKey: nil, aadhaarDocKey: nil, panDocKey: nil, drivingLicenseDocKey: nil,
                fcmToken: PushNotificationManager.shared.fcmToken,
                applicationDetails: vehicleInfo.isEmpty ? nil : vehicleInfo,
                verificationToken: nil, otp: nil, termsAccepted: true
            )
            let created = try await appState.sdk.auth.submitAgentApplication(request: req)
            submittedStatus = created.status
        } catch {
            errorMsg = appState.extractError(error).message
        }
    }
}

struct AdminLoginSheet: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @Environment(\.dismiss) private var dismiss
    @State private var identifier = ""
    @State private var password = ""
    @State private var errorMsg: String?

    var body: some View {
        NavigationStack {
            Form {
                Section("Restricted Portal") {
                    TextField("Administrator username or email", text: $identifier)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField("Password", text: $password)
                }
                if let errorMsg {
                    Section { Text(errorMsg).foregroundColor(GoScrapTheme.errorCoral) }
                }
                Section {
                    Button("Verify & Sign In as Admin") {
                        Task {
                            do {
                                let session = try await appState.sdk.auth.adminLogin(
                                    usernameOrEmail: identifier,
                                    password: password,
                                    deviceName: UIDevice.current.name,
                                    fcmToken: PushNotificationManager.shared.fcmToken
                                )
                                appState.session = session
                                dismiss()
                            } catch {
                                errorMsg = appState.extractError(error).message
                            }
                        }
                    }
                    .foregroundColor(GoScrapTheme.ecoGreen)
                }
            }
            .navigationTitle("Admin Sign-In")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

struct ForgotPasswordSheet: View {
    @EnvironmentObject private var appState: GoScrapAppState
    @Environment(\.dismiss) private var dismiss
    let initialEmail: String
    @State private var email = ""
    @State private var code = ""
    @State private var newPassword = ""
    @State private var confirmPassword = ""
    @State private var showNew = false
    @State private var showConfirm = false
    @State private var step = 0
    @State private var message: String?
    @State private var errorMsg: String?

    var body: some View {
        NavigationStack {
            Form {
                if step == 0 {
                    Section("Registered Email") {
                        TextField("Email address", text: $email)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.emailAddress)
                        Button("Send Reset Code") {
                            Task {
                                do {
                                    let res = try await appState.sdk.auth.forgotPassword(email: email)
                                    message = res.message
                                    errorMsg = nil
                                    step = 1
                                } catch {
                                    errorMsg = appState.extractError(error).message
                                }
                            }
                        }
                        .foregroundColor(GoScrapTheme.ecoGreen)
                    }
                } else if step == 1 {
                    Section("Reset Password") {
                        TextField("6-digit Reset Code", text: $code).keyboardType(.numberPad)
                        HStack {
                            if showNew { TextField("New Password", text: $newPassword) }
                            else { SecureField("New Password", text: $newPassword) }
                            Button { showNew.toggle() } label: { Image(systemName: showNew ? "eye.slash" : "eye") }
                        }
                        HStack {
                            if showConfirm { TextField("Confirm New Password", text: $confirmPassword) }
                            else { SecureField("Confirm New Password", text: $confirmPassword) }
                            Button { showConfirm.toggle() } label: { Image(systemName: showConfirm ? "eye.slash" : "eye") }
                        }
                        Button("Reset Password") {
                            Task {
                                do {
                                    let res = try await appState.sdk.auth.resetPassword(
                                        email: email, code: code,
                                        newPassword: newPassword, confirmPassword: confirmPassword
                                    )
                                    message = res.message
                                    errorMsg = nil
                                    step = 2
                                } catch {
                                    errorMsg = appState.extractError(error).message
                                }
                            }
                        }
                        .foregroundColor(GoScrapTheme.ecoGreen)
                    }
                } else {
                    Section { Text(message ?? "Password updated.").foregroundColor(GoScrapTheme.ecoGreen) }
                }
                if let errorMsg { Section { Text(errorMsg).foregroundColor(GoScrapTheme.errorCoral) } }
            }
            .navigationTitle("Reset Password")
            .onAppear { email = initialEmail }
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}
