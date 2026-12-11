import ParchmentKit
import SwiftUI

/// `RouteBuilder.vue`: the route being drawn, in the sheet while the map takes the taps. New at `/routes/new` (or a
/// file waiting in `pendingImport`), an edit at `/routes/:id/edit`.
struct RouteBuilderView: View {
    @Environment(MapStore.self) private var map
    let route: AppRoute

    @State private var saving = false
    @State private var sharing: SharedFile?
    @State private var releaseUndo: (() -> Void)?

    private struct SharedFile: Identifiable {
        let url: URL
        var id: String { url.absoluteString }
    }

    private let store = RouteBuilderStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        List(selection: RouteInsightsStore.shared.climbSelection) {
            HStack(spacing: 4) {
                modePicker
                history
            }
            .bareListRow()
            RouteBuilderOptions(store: store).bareListRow()
            shapingRow.bareListRow()
            stats.bareListRow()
            actions.bareListRow()
            if let path = store.path, path.geometry.count > 1 {
                RouteClimbSection(geometry: path.geometry, elevation: path.elevation)
                RouteTurnSection(geometry: path.geometry, segments: path.segments)
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .navigationTitle(Text(store.editingRouteId == nil ? "library.routeBuilder.title.create" : "library.routeBuilder.title.edit"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { SheetCloseRoom() }
        .sheet(isPresented: $saving) {
            RouteSaveSheet(store: store) { saved in
                saving = false
                if store.editingRouteId != nil { router.back() } else { router.replace(with: .routeDetail(id: saved.id)) }
            }
        }
        .sheet(item: $sharing) { file in
            ActivityView(url: file.url, title: name).presentationDetents([.medium, .large])
        }
        .task(id: route) { await load() }
        .onAppear { releaseUndo = HistoryStore.shared.claim(.init(undo: { store.undo() }, redo: { store.redo() })) }
        .onDisappear {
            releaseUndo?()
            if !router.contentStack.contains(route) { store.reset() }
        }
    }

    private var name: String { store.suggestedName.nilIfEmpty ?? String(localized: "library.routeBuilder.defaultName") }

    private var modePicker: some View {
        Picker(selection: Binding(get: { store.mode }, set: { store.setMode($0) })) {
            ForEach([RouteModes.walking, RouteModes.cycling, RouteModes.driving], id: \.self) { mode in
                Label(RouteModes.label(mode), systemImage: Self.symbol(mode)).labelStyle(.iconOnly).tag(mode)
            }
        } label: {
            Text("directions.title")
        }
        .pickerStyle(.segmented)
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }

    private var history: some View {
        HStack(spacing: 0) {
            historyButton("general.undo", "arrow.uturn.backward", enabled: store.canUndo) { store.undo() }
            historyButton("general.redo", "arrow.uturn.forward", enabled: store.canRedo) { store.redo() }
        }
        .buttonStyle(.borderless)
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }

    private func historyButton(_ key: LocalizedStringKey, _ symbol: String, enabled: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.body.weight(.medium)).frame(width: 40, height: 40).contentShape(.rect)
        }
        .disabled(!enabled)
        .accessibilityLabel(Text(key))
        .help(Text(key))
    }

    private static func symbol(_ mode: String) -> String {
        switch mode {
        case RouteModes.cycling: "bicycle"
        case RouteModes.driving: "car.fill"
        default: "figure.walk"
        }
    }

    /// Maps' custom route actions: labelled tiles, or bare symbols where the labels don't fit.
    private var shapingRow: some View {
        ViewThatFits(in: .horizontal) {
            shapingTiles(labelled: true)
            shapingTiles(labelled: false)
        }
        .buttonStyle(.borderless)
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }

    private func shapingTiles(labelled: Bool) -> some View {
        let loop = store.isClosedLoop
        return GlassEffectContainer(spacing: 8) { HStack(spacing: 8) {
            shaping("library.routeBuilder.reverse", "arrow.left.arrow.right", labelled: labelled, enabled: store.canRoute) { store.reverse() }
            shaping("library.routeBuilder.outAndBack", "arrow.uturn.down", labelled: labelled, enabled: store.canRoute && !loop,
                    hint: loop ? "library.routeBuilder.alreadyLoop" : nil) { store.outAndBack() }
            shaping("library.routeBuilder.closeLoop", "arrow.trianglehead.counterclockwise", labelled: labelled, enabled: store.canRoute && !loop,
                    hint: loop ? "library.routeBuilder.alreadyLoop" : nil) { store.closeLoop() }
            Menu {
                Button("library.routeBuilder.exportGpx", systemImage: "square.and.arrow.down", action: exportGpx).disabled(!store.canRoute)
                Divider()
                Button("library.routeBuilder.removeLastPoint", systemImage: "arrow.uturn.left", action: { store.removeLast() }).disabled(!store.hasWaypoints)
                Button("library.routeBuilder.clearAll", systemImage: "trash", role: .destructive, action: { store.clear() }).disabled(!store.hasWaypoints)
            } label: {
                tile("general.more", "ellipsis", labelled: labelled)
            }
            .accessibilityLabel(Text("general.more"))
        } }
    }

    private func shaping(_ key: LocalizedStringKey, _ symbol: String, labelled: Bool, enabled: Bool, hint: LocalizedStringKey? = nil,
                         _ action: @escaping () -> Void) -> some View {
        Button(action: action) { tile(key, symbol, labelled: labelled) }
            .disabled(!enabled)
            .accessibilityLabel(Text(hint ?? key))
            .help(Text(hint ?? key))
    }

    @ViewBuilder
    private func tile(_ key: LocalizedStringKey, _ symbol: String, labelled: Bool) -> some View {
        if labelled {
            ActionLabel(title: key, systemImage: symbol)
        } else {
            ActionTile { Image(systemName: symbol).font(.body.weight(.semibold)) } label: { EmptyView() }
        }
    }

    @ViewBuilder
    private var stats: some View {
        if !store.canRoute {
            Text("library.routeBuilder.hint")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(16)
                .insetCard()
        } else {
            VStack(alignment: .leading, spacing: 6) {
                ZStack(alignment: .topTrailing) {
                    if let path = store.path {
                        RouteStatsCard(stats: RouteBody.Stats(distance: path.stats.distance, duration: path.stats.duration,
                                                              elevationGain: path.stats.elevationGain, elevationLoss: path.stats.elevationLoss),
                                       insights: path.geometry.count > 1
                                           ? RouteInsightsView(geometry: path.geometry, elevation: path.elevation, segments: path.segments,
                                                               mode: store.mode)
                                           : nil)
                    } else {
                        Text(verbatim: "—").font(.title2.weight(.semibold)).frame(maxWidth: .infinity, alignment: .leading).padding(16)
                            .insetCard()
                    }
                    if store.isRouting { ProgressView().padding(16) }
                }
                if let error = store.routeError {
                    InlineNotice(verbatim: error, systemImage: "exclamationmark.triangle", tint: .red)
                }
            }
        }
    }

    private var actions: some View {
        HStack(spacing: 8) {
            Button {
                if let directions = store.directions { router.push(directions) }
            } label: {
                Text("directions.title").frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            Button { saving = true } label: {
                Text(store.editingRouteId == nil ? "library.routeBuilder.save.route" : "library.routeBuilder.save.changes").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
        }
        .controlSize(.large)
        .disabled(!store.canRoute)
    }

    private func exportGpx() {
        let body = RouteBody(json: store.body.objectValue ?? [:])
        let file = FileManager.default.temporaryDirectory.appending(path: GeoWrite.filename(name, extension: "gpx"))
        guard (try? RouteGpx.gpx(name: name, description: nil, mode: store.mode, body: body).write(to: file, atomically: true, encoding: .utf8)) != nil
        else { return }
        sharing = SharedFile(url: file)
    }

    /// Keeps a drawing in progress when the page comes back; otherwise opens what the route names.
    private func load() async {
        guard store.session != route || !store.isActive else { return }
        switch route {
        case .routeBuilderEdit(let id):
            store.start(route)
            guard case .found(let saved) = await RoutesStore.shared.fetch(id), let body = saved.body else { return }
            store.startEditing(route, routeId: saved.id, mode: saved.mode, scheme: saved.scheme, body: body, name: saved.name ?? "")
            fit()
        default:
            if let imported = store.pendingImport {
                store.pendingImport = nil
                store.startEditing(route, routeId: nil, mode: RouteModes.walking, scheme: .serverKey,
                                   body: ["waypoints": .array(imported.waypoints.map(\.json))], name: imported.name)
                fit()
            } else {
                store.start(route)
            }
        }
    }

    private func fit() {
        let points = store.geometry.map { Coordinates(lat: $0[1], lng: $0[0]) }
        if points.count > 1 { map.fit(points, maxZoom: 17) }
    }
}

/// Follow roads, Avoid hills, and for cycling Paved only and the bike: drawing options as toggle buttons.
private struct RouteBuilderOptions: View {
    let store: RouteBuilderStore

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                toggle("library.routeBuilder.followRoads", "point.topleft.down.to.point.bottomright.curvepath",
                       Binding(get: { store.followRoads }, set: { store.followRoads = $0 }))
                if store.mode != RouteModes.driving {
                    toggle("library.routeBuilder.avoidHills", "mountain.2",
                           Binding(get: { store.preferences.avoidHills }, set: { on in store.setPreferences { $0.avoidHills = on } }))
                }
                if store.mode == RouteModes.cycling {
                    toggle("library.routeBuilder.pavedOnly", "road.lanes",
                           Binding(get: { store.preferences.preferPaved }, set: { on in store.setPreferences { $0.preferPaved = on } }))
                    Menu {
                        Picker(selection: Binding(get: { store.preferences.bicycleType ?? "" },
                                                  set: { type in store.setPreferences { $0.bicycleType = type.nilIfEmpty } })) {
                            Text("library.routeBuilder.bikes.hybrid").tag("")
                            Text("library.routeBuilder.bikes.road").tag("Road")
                            Text("library.routeBuilder.bikes.gravel").tag("Mountain")
                        } label: {
                            EmptyView()
                        }
                    } label: {
                        Label(bikeLabel, systemImage: "bicycle")
                    }
                    .buttonStyle(.bordered)
                }
            }
            .controlSize(.small)
            .font(.subheadline)
        }
        .scrollClipDisabled()
    }

    private var bikeLabel: LocalizedStringKey {
        switch store.preferences.bicycleType {
        case "Road": "library.routeBuilder.bikes.road"
        case "Mountain": "library.routeBuilder.bikes.gravel"
        default: "library.routeBuilder.bike"
        }
    }

    @ViewBuilder
    private func toggle(_ key: LocalizedStringKey, _ symbol: String, _ isOn: Binding<Bool>) -> some View {
        let button = Button { isOn.wrappedValue.toggle() } label: { Label(key, systemImage: symbol) }
            .accessibilityAddTraits(isOn.wrappedValue ? .isSelected : [])
        if isOn.wrappedValue {
            button.buttonStyle(.borderedProminent)
        } else {
            button.buttonStyle(.bordered).tint(.secondary)
        }
    }
}
