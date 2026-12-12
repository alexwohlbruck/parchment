import ParchmentKit
import SwiftUI

/// After choosing a place (31b): how long and how, the mode to go by, and Start, which guides on the phone.
struct RouteOverviewView: View {
    @State private var model: RouteOverviewModel
    @State private var link = PhoneLink.shared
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
            }
            Section {
                MapPreview(.place(model.destination, route: model.path), size: MapPreview.rowSize)
                    .aspectRatio(MapPreview.aspectRatio, contentMode: .fit)
                    .id(model.path)
            }
            if case .route(let route) = model.state {
                if !route.path.isEmpty {
                    SnapshotImage(request: WatchSnapshotRequest(kind: .route, key: WatchSnapshotRequest.routeKey(route.path, mode: model.mode),
                                                                line: WatchPolyline.simplified(route.path), pin: model.destination.coordinates,
                                                                screen: WatchDevice.screen))
                }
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
        .toolbar {
            ToolbarItem(placement: .bottomBar) { start }
        }
        .task {
            model.plan()
            if recent {
                _ = await PhoneLink.shared.send(.addRecent(.init(kind: .place, title: model.destination.name, subtitle: model.subtitle,
                                                                 coordinates: model.destination.coordinates)))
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

    /// The phone guides; without it in reach, the button says so and waits.
    private var start: some View {
        Button {
            starting = true
            Task {
                if await mirror.start(model.destination, mode: model.mode, path: model.path) { WatchRouter.shared.showGuidance() }
                starting = false
            }
        } label: {
            if starting {
                ProgressView()
            } else {
                Text(link.isReachable ? t("guidance.start") : t("watch.route.startOnPhone"))
            }
        }
        .buttonStyle(.glassProminent)
        .disabled(!link.isReachable || starting || !isPlanned)
        .handGestureShortcut(.primaryAction)
    }

    private var isPlanned: Bool {
        if case .route = model.state { true } else { false }
    }
}

/// The plan in a glance: how long in the big text, when it arrives, and for transit the first ride.
private struct PlanSummary: View {
    let plan: LeavePlan

    var body: some View {
        VStack(alignment: .leading) {
            Text(verbatim: DurationFormat.short(plan.duration))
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
                    Text(t("platform.widget.leaveBy.leaveIn", ["duration": DurationFormat.short(plan.leave.timeIntervalSinceNow)]))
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
                }
                .buttonStyle(mode == selection ? AnyPrimitiveButtonStyle(.glassProminent) : AnyPrimitiveButtonStyle(.glass))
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
