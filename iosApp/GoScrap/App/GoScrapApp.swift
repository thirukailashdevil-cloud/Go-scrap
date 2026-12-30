import SwiftUI
import GoScrapShared

@main
struct GoScrapiOSApp: App {
    @UIApplicationDelegateAdaptor(GoScrapAppDelegate.self) private var appDelegate
    @StateObject private var appState = GoScrapAppState()
    @StateObject private var networkMonitor = NetworkStatusMonitor()
    @StateObject private var pushManager = PushNotificationManager.shared

    var body: some Scene {
        WindowGroup {
            VStack(spacing: 0) {
                if !networkMonitor.isOnline {
                    Text("No internet connection — showing cached state")
                        .font(.caption.weight(.medium))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                        .background(GoScrapTheme.errorCoral)
                }
                Group {
                    if !appState.session.isLoggedIn {
                        AuthRootView()
                    } else {
                        switch appState.session.role {
                        case .customer:
                            CustomerRootTabView()
                        case .pickupAgent:
                            AgentRootTabView()
                        case .admin:
                            AdminRootTabView()
                        default:
                            CustomerRootTabView()
                        }
                    }
                }
            }
            .environmentObject(appState)
            .environmentObject(networkMonitor)
            .environmentObject(pushManager)
            .preferredColorScheme(appState.darkModeEnabled ? .dark : nil)
            .onChange(of: pushManager.fcmToken) { token in
                guard let token else { return }
                Task { await appState.syncPushToken(token) }
            }
            .onChange(of: appState.session.isLoggedIn) { loggedIn in
                if loggedIn {
                    pushManager.requestPermissionAndRegister()
                    if let token = pushManager.fcmToken {
                        Task { await appState.syncPushToken(token) }
                    }
                }
            }
        }
    }
}
