import BackgroundTasks
import SwiftUI
import UIKit
import UserNotifications
import Shared

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate

    var body: some Scene {
        WindowGroup {
            // Compose handles status bar, home indicator and keyboard insets itself.
            // Until its first frame, the launch screen's colour.
            ComposeRoot().background(SwiftUI.Color("Ground")).ignoresSafeArea()
                // App links (fitplatform://…), such as the browser coming back from Garmin's sign-in.
                .onOpenURL { url in _ = AppLinks.shared.handle(url: url.absoluteString) }
        }
    }
}

/// The backend's address and logging, from Info.plist and the build configuration.
enum AppSettings {
    static let baseUrl = Bundle.main.object(forInfoDictionaryKey: "APIBaseURL") as? String ?? "http://localhost:8080/"
    #if DEBUG
    static let debugLogging = true
    #else
    static let debugLogging = false
    #endif
}

/// Starts the app's services at launch, and takes Apple's push callbacks: the app's pushes are silent background
/// notifications that make it refresh (docs/06-your-part.md, "Optional").
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        IosShop.companion.kit = Store()
        IosGps.companion.sign = RunActivity()
        // Before launching ends, so the tap that launched the app is heard too.
        UNUserNotificationCenter.current().delegate = self
        // Before any screen: a push can launch the app in the background, without one.
        MainViewControllerKt.startApp(baseUrl: AppSettings.baseUrl, debugLogging: AppSettings.debugLogging)
        // Background notifications need no permission from the user.
        application.registerForRemoteNotifications()
        // Registered before launching ends, as iOS asks.
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Checks.id, using: nil) { task in
            Checks.run(task as! BGAppRefreshTask)
        }
        Checks.schedule()
        return true
    }

    /// A tapped notification opens the page it is about.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        if let page = response.notification.request.content.userInfo["page"] as? String {
            _ = AppLinks.shared.handle(url: page)
        }
        completionHandler()
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        IosPush.shared.tokenReceived(hex: deviceToken.map { String(format: "%02x", $0) }.joined())
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        // A build without the push entitlement (a free Apple ID, or unsigned): the app refreshes when opened.
        NSLog("No push address from Apple: %@", error.localizedDescription)
    }

    func application(
        _ application: UIApplication,
        didReceiveRemoteNotification userInfo: [AnyHashable: Any],
        fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void
    ) {
        IosPush.shared.received(type: userInfo["type"] as? String) { refreshed in
            completionHandler(refreshed.boolValue ? .newData : .noData)
        }
    }
}

/// The check for new runs in the background (BackgroundCheck): asked for every hour or so; iOS decides when, from how
/// the phone is used, and may wait longer. Works without push, so also with a free Apple ID.
enum Checks {
    static let id = "io.fitplatform.check"

    static func schedule() {
        let request = BGAppRefreshTaskRequest(identifier: id)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 60 * 60)
        try? BGTaskScheduler.shared.submit(request)
    }

    static func run(_ task: BGAppRefreshTask) {
        schedule()
        task.expirationHandler = { IosBackground.shared.stop() }
        IosBackground.shared.check { _ in task.setTaskCompleted(success: true) }
    }
}

/// Hosts the shared Compose Multiplatform UI.
struct ComposeRoot: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(baseUrl: AppSettings.baseUrl, debugLogging: AppSettings.debugLogging)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
