import ParchmentKit
import SwiftUI

/// Guidance on the wrist (31c): the turn, then the trip, a page each, turned with the Digital Crown. It shows the watch's own session when the watch guides (31k), else the phone's, mirrored.
struct GuidanceView: View {
    @State private var mirror = GuidanceMirrorStore.shared
    @State private var local = WatchGuidanceSession.shared
    @State private var page = {
        #if DEBUG
        if UserDefaults.standard.object(forKey: "watch-guidance-page") != nil { return UserDefaults.standard.integer(forKey: "watch-guidance-page") }
        return LaunchFixture.screen == "trip" ? 1 : 0
        #else
        0
        #endif
    }()

    var body: some View {
        if let state = local.state ?? mirror.state {
            if state.arrived {
                ArrivedPage(state: state)
            } else {
                TimelineView(.periodic(from: mirror.receivedAt, by: 15)) { timeline in
                    let stale = local.state == nil && WatchGuidanceDisplay.isStale(state, receivedAt: mirror.receivedAt, now: timeline.date)
                    TabView(selection: $page) {
                        TurnPage(state: state, stale: stale, back: local.backToRoute, heading: local.heading)
                            .containerBackground(Color.accentColor.gradient, for: .tabView)
                            .tag(0)
                        TripPage(state: state)
                            .tag(1)
                    }
                    .tabViewStyle(.verticalPage)
                }
            }
        }
    }
}

/// Page 1: the next turn, its distance, the road and the route's progress (E3 glyph, E6 tint). Off the route with no
/// connection, an arrow to it instead (E9). Always On drops the progress bar.
private struct TurnPage: View {
    let state: WatchGuidanceState
    let stale: Bool
    let back: BackToRoute?
    let heading: Double?
    @Environment(\.isLuminanceReduced) private var isLuminanceReduced
    @ScaledMetric(relativeTo: .body) private var laneSize: CGFloat = 22

    var body: some View {
        VStack(alignment: .leading) {
            if let back {
                BackToRouteCard(back: back, heading: heading)
            } else {
                switch WatchGuidanceDisplay.card(state) {
                case .transit(let transit):
                    TransitCard(state: state, transit: transit)
                case .handoff(let kind):
                    HandoffCard(state: state, kind: kind)
                case .turn, .arrived:
                    ManeuverGlyph(maneuver: state.maneuver, exit: state.roundaboutExit, relativeTo: .title, base: 44)
                    Text(verbatim: WatchGuidanceDisplay.title(state))
                        .font(.title)
                        .monospacedDigit()
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                    if let road = WatchGuidanceDisplay.road(state) {
                        Text(verbatim: road)
                            .lineLimit(state.lanes == nil ? 2 : 1)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if let lanes = state.lanes, let kind = ManeuverKind(rawValue: state.maneuver) {
                        LaneStrip(plan: lanes, kind: kind, laneSize: laneSize)
                    }
                    if let then = state.thenRoad, let maneuver = state.thenManeuver {
                        Label {
                            Text(t("watch.guidance.then", ["road": then]))
                        } icon: {
                            ManeuverGlyph(maneuver: maneuver, relativeTo: .footnote, base: 14)
                        }
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    }
                }
            }
            Spacer(minLength: 0)
            if stale {
                Label(t("watch.guidance.phoneAway"), systemImage: "iphone.slash")
                    .font(.footnote)
            } else if let progress = state.progress, !isLuminanceReduced {
                ProgressView(value: progress)
                    .tint(.white)
                    .animation(.default, value: progress)
            }
        }
        .foregroundStyle(stale ? .secondary : .primary)
        .frame(maxWidth: .infinity, alignment: .leading)
        .scenePadding(.horizontal)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(back.map { _ in t("watch.guidance.backToRoute") } ?? WatchGuidanceDisplay.spoken(state))
    }
}

/// *Head back to the route*: an arrow turned toward it by the compass, and how far.
private struct BackToRouteCard: View {
    let back: BackToRoute
    let heading: Double?

    var body: some View {
        Image(systemName: "location.north.fill")
            .font(.title)
            .rotationEffect(.degrees(back.bearing - (heading ?? 0)))
            .accessibilityHidden(true)
        Text(verbatim: GuidanceText.distance(GuidanceDisplay.bannerDistance(back.distance, metric: WatchContextStore.shared.context?.settings.units != .imperial)))
            .font(.title)
            .monospacedDigit()
        Text(t("watch.guidance.backToRoute"))
            .lineLimit(2)
    }
}

/// One segment giving way to the next: *Park*, *Unlock a bike at …*, *Get in your car*, then what follows.
private struct HandoffCard: View {
    let state: WatchGuidanceState
    let kind: HandoffKind

    var body: some View {
        Image(systemName: kind.symbol)
            .font(.title)
            .accessibilityHidden(true)
        if let action = state.headline {
            Text(verbatim: action)
                .font(.title3)
                .lineLimit(2)
        }
        if let then = state.road {
            Text(verbatim: then)
                .font(.footnote)
                .lineLimit(2)
        }
    }
}

/// 14g's stages: waiting with a countdown, riding with the next stop and stops left, and getting off.
private struct TransitCard: View {
    let state: WatchGuidanceState
    let transit: GuidanceActivityAttributes.TransitState

    var body: some View {
        RouteBullet(label: transit.line.name, color: transit.line.color, textColor: transit.line.textColor, size: .md)
        if let headline = state.headline {
            Text(verbatim: headline)
                .font(.title3)
                .lineLimit(2)
        }
        if transit.stage == .waiting, let departure = transit.departure {
            DepartsIn(date: departure)
                .font(.title3)
            if state.scheduled == true {
                Text(t("platform.departure.scheduled"))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
        if let road = state.road {
            Text(verbatim: road)
                .font(.footnote)
                .lineLimit(2)
        }
    }
}

/// "Departs in 4:32", the countdown ticking by itself in place of the banner's duration.
private struct DepartsIn: View {
    let date: Date

    var body: some View {
        let parts = t("guidance.transit.departsIn").components(separatedBy: "{duration}")
        Text(verbatim: parts.first ?? "") + Text(timerInterval: Date.now...max(date, .now), countsDown: true) + Text(verbatim: parts.dropFirst().first ?? "")
    }
}

/// Page 2: when it arrives, what's left, Share arrival, the sound when the watch guides, and Mute, Steps and End.
private struct TripPage: View {
    let state: WatchGuidanceState
    @State private var mirror = GuidanceMirrorStore.shared
    @State private var local = WatchGuidanceSession.shared

    var body: some View {
        List {
            VStack(alignment: .leading) {
                Text(t("guidance.background.eta", ["time": state.arrival.formatted(date: .omitted, time: .shortened)]))
                    .font(.headline)
                Text(verbatim: [state.remaining, state.destination].filter { !$0.isEmpty }.joined(separator: " · "))
                    .foregroundStyle(.secondary)
            }
            .accessibilityElement(children: .combine)
            ShareArrivalRow(state: state)
            if local.isActive, let profile = local.profile {
                VStack(alignment: .leading) {
                    ElevationChart(profile: profile, position: local.along, metric: metric)
                    if let top = profile.toTop(from: local.along) {
                        Text(t("watch.route.toTop", ["distance": DistanceFormat.format(meters: top, units: metric ? .metric : .imperial)]))
                            .font(.footnote)
                    } else {
                        Text(verbatim: ClimbText.text(profile, metric: metric))
                            .font(.footnote)
                    }
                }
            }
            if local.isActive, local.tookOver {
                Label(t("watch.guidance.tookOver"), systemImage: "applewatch")
                    .foregroundStyle(.secondary)
            }
            if local.isActive, local.battery != .normal {
                Label(t("watch.guidance.lowBattery"), systemImage: "battery.25percent")
                    .foregroundStyle(.secondary)
            }
            Button {
                if local.isActive {
                    local.toggleMute()
                } else {
                    Task { await mirror.setMuted(!state.muted) }
                }
            } label: {
                Label(state.muted ? t("guidance.background.unmute") : t("guidance.background.mute"),
                      systemImage: state.muted ? "speaker.slash.fill" : "speaker.wave.2.fill")
            }
            .handGestureShortcut(.primaryAction)
            if local.isActive {
                Picker(t("guidance.sound.title"), selection: Binding(get: { local.voice }, set: { local.setVoice($0) })) {
                    ForEach(WatchVoice.allCases, id: \.self) { voice in
                        Text(t("watch.guidance.voice.\(voice.rawValue)")).tag(voice)
                    }
                }
            }
            let steps = local.isActive ? local.steps : mirror.steps
            if !steps.isEmpty {
                NavigationLink(value: WatchPage.steps(steps)) {
                    Label(t("guidance.menu.steps"), systemImage: "list.bullet")
                }
            }
            Button(role: .destructive) {
                if local.isActive {
                    WatchGuide.shared.end()
                    WatchRouter.shared.home()
                } else {
                    Task { await mirror.end() }
                }
            } label: {
                Label(t("guidance.exitShort"), systemImage: "xmark")
            }
        }
    }
}

private var metric: Bool { WatchContextStore.shared.context?.settings.units != .imperial }

/// Arrived: where, and Done back to home.
private struct ArrivedPage: View {
    let state: WatchGuidanceState

    var body: some View {
        List {
            Label {
                VStack(alignment: .leading) {
                    Text(t("guidance.banner.arrived"))
                        .font(.headline)
                    Text(verbatim: state.destination)
                        .foregroundStyle(.secondary)
                }
            } icon: {
                Image(systemName: "flag.checkered")
            }
            .accessibilityElement(children: .combine)
        }
        .toolbar {
            ToolbarItem(placement: .bottomBar) {
                Button {
                    WatchGuide.shared.end()
                    GuidanceMirrorStore.shared.clear()
                    WatchRouter.shared.home()
                } label: {
                    Text(t("guidance.arrival.done"))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent)
                .handGestureShortcut(.primaryAction)
            }
        }
    }
}
