import SwiftUI
import UIKit
import Shared

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate

    var body: some Scene {
        WindowGroup {
            // Compose handles status bar, home indicator and keyboard insets itself.
            ComposeRoot().ignoresSafeArea()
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
/// notifications that make it refresh (docs/06-your-part.md, item 8).
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        // Before any screen: a push can launch the app in the background, without one.
        MainViewControllerKt.startApp(baseUrl: AppSettings.baseUrl, debugLogging: AppSettings.debugLogging)
        // Background notifications need no permission from the user.
        application.registerForRemoteNotifications()
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        IosPush.shared.tokenReceived(hex: deviceToken.map { String(format: "%02x", $0) }.joined())
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        // A build without the push entitlement (unsigned, or the simulator without it): the app refreshes when opened.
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

/// Hosts the shared Compose Multiplatform UI.
struct ComposeRoot: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(baseUrl: AppSettings.baseUrl, debugLogging: AppSettings.debugLogging)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
