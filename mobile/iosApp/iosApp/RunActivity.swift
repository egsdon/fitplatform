import ActivityKit
import Foundation
import Shared

/// Puts the run being recorded on the lock screen and into the Dynamic Island, for the shared code (IosGps.kt). iPhones
/// before iOS 16.2, and those where it is switched off in the Settings, go without.
final class RunActivity: RunSign {
    /// An Activity<RunAttributes>, a type older iPhones don't have.
    private var current: Any?

    init() {
        guard #available(iOS 16.2, *) else { return }
        // What a run the phone broke off left standing: the recording waits in the app, paused.
        let left = Activity<RunAttributes>.activities
        Task { for activity in left { await activity.end(nil, dismissalPolicy: .immediate) } }
    }

    func show(note: RunNote) {
        guard #available(iOS 16.2, *) else { return }
        let lock = note.lock
        let state = RunAttributes.ContentState(
            title: lock?.distance ?? note.title,
            pace: lock?.pace,
            from: lock?.fromMs.map { Date(timeIntervalSince1970: $0.doubleValue / 1000) },
            time: lock?.time ?? "",
            line: lock?.line,
            along: lock?.along.map { $0.doubleValue },
            stone: lock?.stone
        )
        // Positions come every second or so. Without any for a while the app is gone, and the clock must not go on alone.
        // On a treadmill the app may sleep, and the clock is right.
        let content = ActivityContent(state: state, staleDate: note.indoor ? nil : Date(timeIntervalSinceNow: 10 * 60))
        if let activity = current as? Activity<RunAttributes> {
            Task { await activity.update(content) }
        } else {
            current = try? Activity.request(attributes: RunAttributes(), content: content)
        }
    }

    func end() {
        guard #available(iOS 16.2, *), let activity = current as? Activity<RunAttributes> else { return }
        current = nil
        Task { await activity.end(nil, dismissalPolicy: .immediate) }
    }
}
