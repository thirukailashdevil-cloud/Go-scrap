import Combine
import Foundation
import UIKit
import UserNotifications
#if canImport(FirebaseCore) && canImport(FirebaseMessaging)
import FirebaseCore
import FirebaseMessaging
#endif

/// Handles APNs registration, Firebase Cloud Messaging token updates, foreground presentation,
/// and notification tap deep-link routing on iOS.
final class PushNotificationManager: NSObject, ObservableObject, UNUserNotificationCenterDelegate {
    static let shared = PushNotificationManager()

    @Published var fcmToken: String?
    @Published var pendingConversationId: String?
    @Published var pendingAgentRequestId: String?
    @Published var pendingPickupId: String?

    func configureIfAvailable() {
        #if canImport(FirebaseCore)
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil,
           FirebaseApp.app() == nil {
            FirebaseApp.configure()
        }
        #endif
        UNUserNotificationCenter.current().delegate = self
    }

    func requestPermissionAndRegister() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .badge, .sound]) { granted, _ in
            guard granted else { return }
            DispatchQueue.main.async {
                UIApplication.shared.registerForRemoteNotifications()
            }
        }
    }

    func handleApnsToken(_ deviceToken: Data) {
        #if canImport(FirebaseMessaging)
        Messaging.messaging().apnsToken = deviceToken
        Messaging.messaging().token { [weak self] token, _ in
            DispatchQueue.main.async {
                self?.fcmToken = token
            }
        }
        #endif
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .badge, .sound])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let userInfo = response.notification.request.content.userInfo
        DispatchQueue.main.async {
            if let convId = userInfo["conversationId"] as? String, !convId.isEmpty {
                self.pendingConversationId = convId
            } else if let reqId = userInfo["requestId"] as? String, !reqId.isEmpty {
                self.pendingAgentRequestId = reqId
            } else if let pickupId = userInfo["pickupId"] as? String, !pickupId.isEmpty {
                self.pendingPickupId = pickupId
            }
        }
        completionHandler()
    }
}

final class GoScrapAppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        PushNotificationManager.shared.configureIfAvailable()
        return true
    }

    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        PushNotificationManager.shared.handleApnsToken(deviceToken)
    }
}
