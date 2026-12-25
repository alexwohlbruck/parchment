import ParchmentKit
import SwiftUI
import WidgetKit

/// A line's bullet on a card, grey under night mode so only the system's red shows.
struct ActivityBullet: View {
    let line: ActivityLine
    var size: RouteBullet.Size = .sm

    @Environment(\.isLuminanceReduced) private var dimmed

    var body: some View {
        RouteBullet(label: line.name, color: dimmed ? "#8E8E93" : line.color, textColor: dimmed ? "#FFFFFF" : line.textColor,
                    shape: line.shape, size: size == .lg && !TransitBullets.isCompact(line.name) ? .md : size)
    }
}

/// The bullet where the island has room for only a few letters: whole when its label is short, else a dot in the line's
/// colour, so a long name is never cut to one letter.
struct IslandBullet: View {
    let line: ActivityLine
    var dot: CGFloat = 14

    @Environment(\.isLuminanceReduced) private var dimmed

    var body: some View {
        if TransitBullets.isCompact(line.name) {
            ActivityBullet(line: line).fixedSize()
        } else {
            Circle()
                .fill(dimmed ? Color(css: "#8E8E93") : Color(css: line.color, fallback: .green))
                .frame(width: dot, height: dot)
                .accessibilityLabel(Text(verbatim: line.name))
        }
    }
}

/// Counts down to `date` on its own, with no update: "4:32", then 0:00.
struct Countdown: View {
    let date: Date

    var body: some View {
        // A timer's text takes its widest width, so it's pinned trailing to line up with the clock beneath.
        Text(timerInterval: Date.now...max(date, .now), countsDown: true)
            .monospacedDigit()
            .multilineTextAlignment(.trailing)
    }
}

/// "Departs in 4:32" from the banner's own string, the countdown ticking in place of its duration.
struct DepartsIn: View {
    let date: Date

    var body: some View {
        let parts = (Localized.string("guidance.transit.departsIn") ?? "{duration}").components(separatedBy: "{duration}")
        Text(verbatim: parts.first ?? "") + Text(timerInterval: Date.now...max(date, .now), countsDown: true) + Text(verbatim: parts.dropFirst().first ?? "")
    }
}

/// "3 stops" with a stop glyph.
struct StopsLeft: View {
    let count: Int

    var body: some View {
        Label {
            Text(verbatim: t("guidance.transit.stopsLeft", ["n": count], count: count))
        } icon: {
            Image(systemName: "smallcircle.filled.circle")
        }
        .labelStyle(.titleAndIcon)
        .monospacedDigit()
    }
}

/// The ride as a line of stops in the line's colour, filled to where the rider is, the get-off stop ringed at its end.
struct StopProgressBar: View {
    let passed: Int
    let total: Int
    let color: String?

    @Environment(\.isLuminanceReduced) private var dimmed

    var body: some View {
        GeometryReader { geometry in
            let width = geometry.size.width
            let fraction = total > 0 ? CGFloat(min(passed, total)) / CGFloat(total) : 0
            let tint = dimmed ? Color.primary : Color(css: color, fallback: .green)
            ZStack(alignment: .leading) {
                Capsule().fill(.quaternary).frame(height: 4)
                Capsule().fill(tint).frame(width: max(4, width * fraction), height: 4)
                if total <= 24 {
                    ForEach(0..<total, id: \.self) { i in
                        Circle()
                            .fill(i < passed ? tint : Color.secondary.opacity(0.6))
                            .frame(width: 4, height: 4)
                            .offset(x: width * CGFloat(i) / CGFloat(total) - 2)
                    }
                }
                Circle()
                    .strokeBorder(tint, lineWidth: 2.5)
                    .background(Circle().fill(.background))
                    .frame(width: 10, height: 10)
                    .offset(x: width - 10)
            }
            .frame(height: 10)
            .frame(maxHeight: .infinity)
        }
        .frame(height: 10)
        .accessibilityHidden(true)
    }
}

/// How far along the route, as a thin bar.
struct RouteProgressBar: View {
    let progress: Double

    @Environment(\.isLuminanceReduced) private var dimmed

    var body: some View {
        ProgressView(value: progress)
            .progressViewStyle(.linear)
            .tint(dimmed ? .primary : .green)
            .accessibilityHidden(true)
    }
}

/// A glyph inside a ring that fills with `progress`, for the minimal island.
struct ProgressRing<Content: View>: View {
    let progress: Double?
    var tint: Color = .green
    @ViewBuilder let content: Content

    var body: some View {
        ZStack {
            if let progress {
                Circle().stroke(.white.opacity(0.25), lineWidth: 2)
                Circle().trim(from: 0, to: progress).stroke(tint, style: StrokeStyle(lineWidth: 2, lineCap: .round)).rotationEffect(.degrees(-90))
            }
            content.padding(3)
        }
    }
}

/// A glyph inside a ring that empties as `date` approaches, on its own.
struct CountdownRing<Content: View>: View {
    let date: Date
    var tint: Color = .green
    @ViewBuilder let content: Content

    var body: some View {
        ProgressView(timerInterval: Date.now...max(date, .now), countsDown: true) {
            EmptyView()
        } currentValueLabel: {
            content
        }
        .progressViewStyle(.circular)
        .tint(tint)
    }
}
