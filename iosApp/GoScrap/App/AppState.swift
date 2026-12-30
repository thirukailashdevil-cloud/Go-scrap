import Combine
import Foundation
import SwiftUI
import UIKit
import GoScrapShared

@MainActor
final class GoScrapAppState: ObservableObject {
    let sdk = GoScrapSdk(
        baseUrl: GoScrapConfig.shared.DEFAULT_API_BASE_URL,
        tokenStore: PlatformTokenStore_iosKt.createPlatformTokenStore()
    )

    @Published var session: AuthSession = AuthSession(
        accessToken: "",
        refreshToken: "",
        userId: "",
        goScrapId: "",
        email: "",
        fullName: "",
        phone: "",
        avatarUrl: "",
        role: .customer,
        isEmailVerified: false
    )
    @Published var registrationOtpRequired: Bool = true
    @Published var isLoading: Bool = false
    @Published var errorMessage: String?
    @Published var errorCode: String?
    @Published var infoMessage: String?
    @Published var darkModeEnabled: Bool = false

    init() {
        restoreSession()
        Task { await refreshAuthConfig() }
    }

    func restoreSession() {
        session = sdk.auth.currentSession()
    }

    func refreshAuthConfig() async {
        if let cfg = try? await sdk.auth.getAuthConfig() {
            registrationOtpRequired = cfg.registrationOtpRequired
        }
    }

    func syncPushToken(_ token: String) async {
        guard session.isLoggedIn, !token.isEmpty else { return }
        _ = try? await sdk.auth.registerPushDevice(
            fcmToken: token,
            deviceName: UIDevice.current.name,
            appVersion: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String,
            platform: "ios"
        )
    }

    func logout() async {
        await sdk.auth.logout()
        session = sdk.auth.currentSession()
        errorMessage = nil
        errorCode = nil
        infoMessage = nil
    }

    func clearMessages() {
        errorMessage = nil
        errorCode = nil
        infoMessage = nil
    }

    func extractError(_ error: Error) -> (code: String?, message: String) {
        if let apiErr = (error as NSError).userInfo["KotlinException"] as? GoScrapApiException {
            return (apiErr.errorCode, apiErr.message)
        }
        return (nil, error.localizedDescription)
    }
}
