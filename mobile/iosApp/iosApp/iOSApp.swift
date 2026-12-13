import SwiftUI
import Shared

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup {
            // Compose handles status bar, home indicator and keyboard insets itself.
            ComposeRoot().ignoresSafeArea()
        }
    }
}

/// Hosts the shared Compose Multiplatform UI.
struct ComposeRoot: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        let baseUrl = Bundle.main.object(forInfoDictionaryKey: "APIBaseURL") as? String ?? "http://localhost:8080/"
        #if DEBUG
        let debugLogging = true
        #else
        let debugLogging = false
        #endif
        return MainViewControllerKt.MainViewController(baseUrl: baseUrl, debugLogging: debugLogging)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
