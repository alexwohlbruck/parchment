import ParchmentKit
import SwiftUI

/// The next maneuver at the top of guidance, as `ManeuverBanner.vue` presented like Maps' guidance card: the arrow, the
/// distance large, the road under it, and "Then" with the following turn when it comes close. A status (waiting,
/// rerouting, off route, away, arrived, location off) replaces the maneuver with its headline.
struct ManeuverBanner: View {
    let store: GuidanceStore
    var onPreviewRoute: () -> Void = {}
    /// The larger, arm's-length sizes of the wide layout's dash.
    var dash = false

    private let app = AppStore.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            content
                .padding(.horizontal, dash ? 24 : 20)
                .padding(.vertical, dash ? 20 : 16)
            if headline == nil, store.turnAround == nil, let plan = store.lanesAhead, let next = store.summary?.next {
                Divider().overlay(.white.opacity(0.2))
                LaneStrip(plan: plan, kind: next.instruction.kind, laneSize: dash ? 48 : 40)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, dash ? 8 : 6)
                    .background(.black.opacity(0.06))
            }
            if let then = store.summary?.then, headline == nil, store.turnAround == nil {
                Divider().overlay(.white.opacity(0.2))
                HStack(spacing: 8) {
                    Text("guidance.banner.then").font(dash ? .headline : .subheadline.weight(.semibold))
                    if let route = store.followed { ManeuverIconView(step: then, on: route, size: dash ? 28 : 22) }
                    Spacer()
                }
                .padding(.horizontal, dash ? 24 : 20)
                .frame(height: dash ? 46 : 40)
                .background(.black.opacity(0.12))
            }
        }
        .foregroundStyle(.white)
        .background(Self.fill, in: .rect(cornerRadius: 28, style: .continuous))
        .glassEffect(.clear, in: .rect(cornerRadius: 28, style: .continuous))
        .animation(.smooth, value: headline?.title)
        .animation(.smooth, value: store.lanesAhead)
        .accessibilityElement(children: .combine)
    }

    /// Maps' guidance green, deeper in dark mode.
    static let fill = Color(light: Color(red: 0.11, green: 0.42, blue: 0.27), dark: Color(red: 0.07, green: 0.30, blue: 0.19))

    private static func headText(_ cue: TurnAroundCue) -> String {
        let heading = t("guidance.voice.headings.\(cue.heading.rawValue)")
        guard let road = cue.road else { return t("guidance.banner.head", ["heading": heading]) }
        return t("guidance.banner.headOn", ["heading": heading, "road": road])
    }

    private var metric: Bool { app.unitSystem == .metric }

    private var headline: (title: String, hint: String?)? {
        if store.isLocationOff { return (t("guidance.background.locationOff"), t("guidance.background.locationOffHint")) }
        if store.isWaitingForLocation { return (t("guidance.waitingForLocation"), nil) }
        switch store.status {
        case .arrived: return (t("guidance.banner.arrived"), nil)
        case .away: return (t("guidance.banner.away"), t("guidance.banner.awayHint"))
        case .rerouting: return (t("guidance.banner.rerouting"), nil)
        case .navigating: return store.isOffRoute ? (t("guidance.banner.offRoute"), t("guidance.banner.offRouteHint")) : nil
        }
    }

    @ViewBuilder
    private var content: some View {
        if let headline {
            VStack(alignment: .leading, spacing: 6) {
                Text(verbatim: headline.title).scaledFont(dash ? 32 : 28, weight: .bold, relativeTo: .title, cap: .accessibility2).lineLimit(2)
                if let hint = headline.hint { Text(verbatim: hint).font(dash ? .title3 : .body).opacity(0.85) }
                if store.status == .away {
                    Button("guidance.preview.previewRoute", action: onPreviewRoute)
                        .actionButton()
                        .environment(\.colorScheme, .dark)
                        .padding(.top, 4)
                }
                if store.isLocationOff {
                    Button("guidance.background.openSettings") {
                        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                    }
                    .actionButton()
                    .environment(\.colorScheme, .dark)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } else if let cue = store.turnAround {
            HStack(alignment: .center, spacing: dash ? 20 : 16) {
                ManeuverIconView(kind: .uturn, drivingSide: store.followed?.drivingSide ?? .right, size: dash ? 64 : 48)
                VStack(alignment: .leading, spacing: 2) {
                    Text("guidance.banner.turnAround").scaledFont(dash ? 32 : 28, weight: .bold, relativeTo: .title, cap: .accessibility2).lineLimit(2)
                    Text(verbatim: Self.headText(cue)).font(dash ? .title3 : .body).lineLimit(1).opacity(0.85)
                }
                Spacer(minLength: 0)
            }
        } else if let next = store.summary?.next, let session = store.session {
            HStack(alignment: .top, spacing: dash ? 20 : 16) {
                ManeuverIconView(step: next, on: session.route, size: dash ? 64 : 48)
                VStack(alignment: .leading, spacing: 2) {
                    if let meters = store.summary?.distanceToNext {
                        let distance = GuidanceDisplay.bannerDistance(meters, metric: metric)
                        HStack(alignment: .firstTextBaseline, spacing: 4) {
                            Text(verbatim: distance.value).scaledFont(dash ? 52 : 42, weight: .bold, relativeTo: .largeTitle, cap: .accessibility2).monospacedDigit()
                                .contentTransition(.numericText())
                            Text(t("guidance.units.\(distance.unit.rawValue)")).scaledFont(dash ? 28 : 24, weight: .semibold, relativeTo: .title, cap: .accessibility2)
                        }
                        .accessibilityElement(children: .combine)
                        .accessibilityAddTraits(.updatesFrequently)
                        .accessibilityShowsLargeContentViewer()
                    }
                    let rich = store.nextInstruction
                    if let road = GuidanceText.nextRoad(session.route, next, s: store.puck?.s ?? 0, rich: rich, destination: session.destination) {
                        Text(verbatim: road).scaledFont(dash ? 26 : 22, weight: .semibold, relativeTo: .title2, cap: .accessibility2).lineLimit(2).opacity(0.92)
                            .accessibilityShowsLargeContentViewer()
                    }
                    if let cue = rich.flatMap({ InstructionText.bannerCue($0) }) {
                        Text(verbatim: cue).font(dash ? .title3 : .body).lineLimit(1).opacity(0.75)
                    }
                }
                Spacer(minLength: 0)
            }
        }
    }
}

extension Color {
    init(light: Color, dark: Color) {
        self.init(uiColor: UIColor { $0.userInterfaceStyle == .dark ? UIColor(dark) : UIColor(light) })
    }
}
