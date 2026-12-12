import ParchmentKit
import SwiftUI

/// After choosing a place (31b): how long and how, up to 3 routes to choose from (31o), the mode to go by, and Start,
/// which guides here or on the phone (31k).
struct RouteOverviewView: View {
    @State private var model: RouteOverviewModel
    @State private var mirror = GuidanceMirrorStore.shared
    @State private var starting = false

    init(destination: WatchDestination, subtitle: String?) {
        _model = State(initialValue: RouteOverviewModel(destination: destination, subtitle: subtitle, context: WatchContextStore.shared.context))
    }

    var body: some View {
        List {
            Section {
                plan
            } footer: {
                if let subtitle = model.subtitle {
                    Text(verbatim: subtitle).lineLimit(1)
                }
            }
            if let profile = model.route?.profile {
                Section {
                    VStack(alignment: .leading) {
                        Text(verbatim: ClimbText.text(profile, metric: metric))
                            .font(.footnote)
                        ElevationChart(profile: profile, metric: metric)
                    }
                }
            }
            Section {
                ModePicker(selection: model.mode, select: model.select)
                    .listRowBackground(Color.clear)
                start
                    .listRowBackground(Color.clear)
            }
            Section {
                MapPreview(.place(model.destination, route: model.path), size: MapPreview.rowSize)
                    .aspectRatio(MapPreview.aspectRatio, contentMode: .fit)
                    .id(model.path)
            }
            if let route = model.route {
                NavigationLink(value: WatchPage.steps(route.steps)) {
                    Label(t("guidance.menu.steps"), systemImage: "list.bullet")
                }
            }
            if mirror.needsPhone {
                Text(t("watch.guidance.needsPhone"))
                    .foregroundStyle(.secondary)
            }
        }
        .navigationTitle(Text(verbatim: model.destination.name))
        .task {
            model.plan()
        }
        #if DEBUG
        .onChange(of: model.route?.plan.duration) { _, duration in
            if duration != nil, LaunchFixture.once("watch-start") { startHere() }
        }
        #endif
        .onChange(of: model.path) { _, path in
            if !WatchGuidanceSession.shared.isActive { RouteCorridor.shared.prefetch(path, guiding: false) }
        }
    }

    /// The plan in the first glance: how long, or why there's no time.
    @ViewBuilder
    private var plan: some View {
        switch model.state {
        case .loading:
            ProgressView()
                .frame(maxWidth: .infinity)
        case .routes(let routes) where routes.count > 1:
            ForEach(Array(routes.enumerated()), id: \.offset) { index, route in
                RouteChoice(route: route, index: index, total: routes.count, selected: index == model.selected) {
                    model.selected = index
                }
            }
        case .routes(let routes):
            if let route = routes.first { PlanSummary(plan: route.plan) }
        case .noRoute:
            Text(t("directions.noRoutes"))
                .foregroundStyle(.secondary)
        case .offline:
            Text(t("watch.offline.times"))
                .foregroundStyle(.secondary)
        }
    }

    private func startHere() {
        guard let route, !route.guidedSegments.isEmpty else { return }
        WatchGuide.shared.start(.init(segments: route.guidedSegments, destination: model.destination.name, planId: route.trip?.id,
                                      startedAt: .now, profile: route.profile))
        WatchRouter.shared.showGuidance()
    }

    /// Guides on the watch with no phone in reach or when *Guide on* says so; otherwise the phone guides.
    private var start: some View {
        Button {
            if WatchGuide.shared.guidesHere(model.mode), let route, !route.guidedSegments.isEmpty {
                return startHere()
            }
            starting = true
            Task {
                if await mirror.start(model.destination, mode: model.mode, path: model.path) { WatchRouter.shared.showGuidance() }
                starting = false
            }
        } label: {
            if starting {
                ProgressView()
            } else {
                Text(t("guidance.start"))
                    .frame(maxWidth: .infinity)
            }
        }
        .buttonStyle(.glassProminent)
        .disabled(starting || route == nil)
        .handGestureShortcut(.primaryAction)
    }

    private var route: WatchRoute? { model.route }

    private var metric: Bool { WatchContextStore.shared.context?.settings.units != .imperial }
}

/// The plan in a glance: how long in the big text, when it arrives, and for transit the first ride.
private struct PlanSummary: View {
    let plan: LeavePlan

    var body: some View {
        VStack(alignment: .leading) {
            Text(verbatim: DurationFormat.long(plan.duration))
                .font(.title2)
            Text(t("guidance.background.eta", ["time": plan.arrive.formatted(date: .omitted, time: .shortened)]))
                .foregroundStyle(.secondary)
            if let ride = plan.rides.first {
                HStack {
                    ForEach(Array(plan.rides.enumerated()), id: \.offset) { _, ride in
                        RouteBullet(ride.bullet)
                    }
                }
                Text(verbatim: [ride.departs.formatted(date: .omitted, time: .shortened), ride.from].compactMap { $0 }.joined(separator: " · "))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                if plan.leave > .now {
                    Text(verbatim: WatchTravelTime.leaveIn(plan.leave.timeIntervalSinceNow, mode: "transit").text ?? "")
                        .font(.footnote)
                }
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// One of up to 3 routes: how long in the big text, then *via Main St* or the line bullets, and when it arrives.
private struct RouteChoice: View {
    let route: WatchRoute
    let index: Int
    let total: Int
    let selected: Bool
    let select: () -> Void

    var body: some View {
        Button(action: select) {
            HStack {
                VStack(alignment: .leading) {
                    Text(verbatim: DurationFormat.long(route.plan.duration))
                        .font(.headline)
                    if !route.plan.rides.isEmpty {
                        HStack {
                            ForEach(Array(route.plan.rides.enumerated()), id: \.offset) { _, ride in
                                RouteBullet(ride.bullet)
                            }
                        }
                    }
                    Text(verbatim: [via, arrive].compactMap { $0 }.joined(separator: " · "))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                Spacer(minLength: 0)
                if selected {
                    Image(systemName: "checkmark")
                        .foregroundStyle(.tint)
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private var via: String? {
        guard route.plan.rides.isEmpty, let street = route.via else { return nil }
        return t("guidance.alternatives.via", ["street": street])
    }

    private var arrive: String {
        t("guidance.background.eta", ["time": route.plan.arrive.formatted(date: .omitted, time: .shortened)])
    }

    /// *Route 2 of 3, 14 minutes, via Main Street, arrive 9:14*.
    private var spoken: String {
        let lines = route.plan.rides.map(\.bullet.label).filter { !$0.isEmpty }
        return [t("watch.route.choice", ["n": index + 1, "total": total]), DurationFormat.long(route.plan.duration), via,
                lines.isEmpty ? nil : lines.joined(separator: ", "), arrive]
            .compactMap { $0 }.joined(separator: ", ")
    }
}

/// Walking, cycling, transit and driving, the chosen one prominent.
private struct ModePicker: View {
    let selection: String
    let select: (String) -> Void

    var body: some View {
        HStack {
            ForEach(WatchModes.all, id: \.self) { mode in
                Button {
                    select(mode)
                } label: {
                    Image(systemName: WatchModes.symbol(mode))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(mode == selection ? AnyPrimitiveButtonStyle(.glassProminent) : AnyPrimitiveButtonStyle(.glass))
                .buttonBorderShape(.circle)
                .accessibilityLabel(t("directions.preferences.modes.\(mode)"))
                .accessibilityAddTraits(mode == selection ? .isSelected : [])
            }
        }
    }
}

/// Lets the picker swap between two stock styles.
private struct AnyPrimitiveButtonStyle: PrimitiveButtonStyle {
    private let make: (Configuration) -> AnyView

    init(_ style: some PrimitiveButtonStyle) {
        make = { AnyView(style.makeBody(configuration: $0)) }
    }

    func makeBody(configuration: Configuration) -> some View { make(configuration) }
}
