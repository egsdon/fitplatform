import ActivityKit
import SwiftUI
import WidgetKit

@main
struct RunWidgets: WidgetBundle {
    var body: some Widget { RunOnLockScreen() }
}

/// The run being recorded: how far, the clock, and the road to the next stone.
struct RunOnLockScreen: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: RunAttributes.self) { context in
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .firstTextBaseline) {
                    Text(context.state.title).font(.sign(38)).lineLimit(1).minimumScaleFactor(0.6)
                    Spacer(minLength: 12)
                    RunClock(state: context.state, stale: context.isStale).font(.sign(38))
                }
                RoadToStone(state: context.state)
                Below(state: context.state)
            }
            .padding(16)
            .foregroundStyle(.white)
            .activityBackgroundTint(Dusk.ground)
            .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Text(context.state.title).font(.sign(28)).lineLimit(1).minimumScaleFactor(0.6)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    RunClock(state: context.state, stale: context.isStale).font(.sign(28))
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading, spacing: 8) {
                        RoadToStone(state: context.state)
                        Below(state: context.state)
                    }
                }
            } compactLeading: {
                Image(systemName: "figure.run").foregroundStyle(Dusk.orange)
            } compactTrailing: {
                RunClock(state: context.state, stale: context.isStale).font(.sign(15)).frame(maxWidth: 56)
            } minimal: {
                Image(systemName: "figure.run").foregroundStyle(Dusk.orange)
            }
            .keylineTint(Dusk.orange)
        }
    }
}

/// The app's colours (designsystem/Theme.kt).
private enum Dusk {
    static let ground = Color(red: 0x14 / 255, green: 0x12 / 255, blue: 0x1F / 255)
    static let road = Color(red: 0x3A / 255, green: 0x34 / 255, blue: 0x4C / 255)
    static let orange = Color(red: 0xFF / 255, green: 0x8A / 255, blue: 0x4F / 255)
    static let muted = Color(red: 0xB0 / 255, green: 0xA9 / 255, blue: 0xC2 / 255)
}

private extension Font {
    /// Narrow and bold like the app's signs, in the phone's own type.
    static func sign(_ size: CGFloat) -> Font { .system(size: size, weight: .bold).width(.condensed).monospacedDigit() }
}

/// Runs by itself, second by second. It stands while the run is paused, and when nothing was heard of it for a while.
private struct RunClock: View {
    let state: RunAttributes.ContentState
    let stale: Bool

    var body: some View {
        if let from = state.from, !stale {
            Text(timerInterval: from...from.addingTimeInterval(24 * 60 * 60), countsDown: false)
                .multilineTextAlignment(.trailing).lineLimit(1).minimumScaleFactor(0.6)
        } else {
            Text(state.time).lineLimit(1).minimumScaleFactor(0.6)
        }
    }
}

/// The kilometre or mile under way as a road, with the runner on it and its stone at the end. None on a treadmill.
private struct RoadToStone: View {
    let state: RunAttributes.ContentState

    var body: some View {
        if let along = state.along, let stone = state.stone {
            HStack(spacing: 8) {
                GeometryReader { road in
                    let there = max(8, road.size.width * along)
                    ZStack(alignment: .leading) {
                        Capsule().fill(Dusk.road)
                        Capsule().fill(Dusk.orange).frame(width: there)
                        Circle().fill(.white).frame(width: 12, height: 12).offset(x: min(there, road.size.width) - 10)
                    }
                    .frame(height: 6).frame(maxHeight: .infinity)
                }
                Text(stone).font(.sign(15)).foregroundStyle(Dusk.ground)
                    .padding(.horizontal, 7).padding(.vertical, 2)
                    .background(UnevenStone().fill(.white))
            }
            .frame(height: 22)
            .accessibilityHidden(true)
        }
    }
}

/// A milestone: round above, square below.
private struct UnevenStone: Shape {
    func path(in rect: CGRect) -> Path {
        let r = min(rect.width, rect.height) / 2
        var p = Path()
        p.move(to: CGPoint(x: rect.minX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.minY + r))
        p.addArc(center: CGPoint(x: rect.minX + r, y: rect.minY + r), radius: r, startAngle: .degrees(180), endAngle: .degrees(270), clockwise: false)
        p.addLine(to: CGPoint(x: rect.maxX - r, y: rect.minY))
        p.addArc(center: CGPoint(x: rect.maxX - r, y: rect.minY + r), radius: r, startAngle: .degrees(270), endAngle: .degrees(0), clockwise: false)
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        p.closeSubpath()
        return p
    }
}

/// The pace, and what comes next.
private struct Below: View {
    let state: RunAttributes.ContentState

    var body: some View {
        if state.pace != nil || state.line != nil {
            HStack {
                if let line = state.line { Text(line).lineLimit(1) }
                Spacer(minLength: 12)
                if let pace = state.pace { Text(pace).foregroundStyle(Dusk.muted) }
            }
            .font(.system(size: 15, weight: .medium))
        }
    }
}
