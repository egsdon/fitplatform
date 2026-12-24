import ActivityKit
import Foundation

/// What the lock screen and the Dynamic Island show of a run: filled by the app (RunActivity.swift), drawn by the
/// extension (iosWidgets). The words come in the app's language, so the extension has none of its own.
@available(iOS 16.1, *)
struct RunAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        /// "3.4 km", or "Treadmill" where nobody knows how far yet.
        var title: String
        var pace: String?
        /// When the clock would have begun without the pauses; nil while it is paused.
        var from: Date?
        /// The time as it stands, for a pause.
        var time: String
        /// The next turn, or that it is paused.
        var line: String?
        /// How far along the kilometre or mile it is, 0 to 1, and the number on the stone at its end.
        var along: Double?
        var stone: String?
    }
}
