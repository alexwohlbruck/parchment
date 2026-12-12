import ParchmentKit
import SwiftUI

/// After choosing a place (31b): how long and how, the mode to go by, and Start, which guides here or on the phone (31k).
struct RouteOverviewView: View {
    @State private var model: RouteOverviewModel
    @State private var mirror = GuidanceMirrorStore.shared
    @State private var starting = false
    private let recent: Bool

    /// `recent` adds the place to the phone's recents, for one opened from search.
    init(destination: WatchDestination, subtitle: String?, recent: Bool = false) {
        _model = State(initialValue: RouteOverviewModel(destination: destination, subtitle: subtitle, context: WatchContextStore.shared.context))
        self.recent = recent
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
            if case .route(let route) = model.state {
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
            if recent {
                WatchContextStore.shared.addRecent(.init(kind: .place, title: model.destination.name, subtitle: model.subtitle,
                                                         coordinates: model.destination.coordinates))
            }
        }
    }

    /// The plan in the first glance: how long, or why there's no time.
    @ViewBuilder
    private var plan: some View {
        switch model.state {
        case .loading:
            ProgressView()
                .frame(maxWidth: .infinity)
        case .route(let route):
            PlanSummary(plan: route.plan)
        case .noRoute:
            Text(t("directions.noRoutes"))
                .foregroundStyle(.secondary)
        case .offline:
            Text(t("watch.offline.times"))
                .foregroundStyle(.secondary)
        }
    }

    /// Guides on the watch with no phone in reach or when *Guide on* says so; otherwise the phone guides.
    private var start: some View {
        Button {
            if WatchGuide.shared.guidesHere(model.mode), let route, !route.guidedSegments.isEmpty {
                WatchGuide.shared.start(.init(segments: route.guidedSegments, destination: model.destination.name, planId: route.trip?.id,
                                              startedAt: .now))
                return WatchRouter.shared.showGuidance()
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

    private var route: WatchRoute? {
        if case .route(let route) = model.state { route } else { nil }
    }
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
