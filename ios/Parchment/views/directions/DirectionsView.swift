import ParchmentKit
import SwiftUI

/// `Directions.vue`, presented as Maps' directions card: the stops pinned at the top, then the modes, the toolbar and
/// the trips. While a stop is being typed, its suggestions replace the trips.
struct DirectionsView: View {
    @Environment(Router.self) private var router
    let route: AppRoute

    @State private var texts = ["", ""]
    @State private var focus: Int?
    @State private var suggestions = WaypointSuggestionsModel()
    @State private var showsTime = false
    @State private var timeStop: StopRef?
    @State private var showsPreferences = false
    @State private var hasOpened = false
    /// A stop waiting for the first fix to become Current location.
    @State private var awaitingLocation: Int?
    @State private var navigationInset: CGFloat = 0
    @State private var stopsHeight: CGFloat = 0
    /// The modes and the trip options under the stops, which the peek shows in full, as Maps' directions card does.
    @State private var controlsHeight: CGFloat = 0
    @State private var lastQuietPlan = Date.distantPast
    @State private var lastMissedReplan = Date.distantPast
    /// Fields the rider has typed in since focusing them.
    @State private var edited: Set<Int> = []
    @State private var destination = DestinationArrivalsModel()
    @Environment(\.locale) private var locale
    @Environment(\.pageSurface) private var surface
    @Environment(\.scenePhase) private var scenePhase

    @Environment(DirectionsStore.self) private var store
    private let location = LocationService.shared
    @Environment(MapStore.self) private var map
    @Environment(SheetStore.self) private var sheets

    private static let inset: CGFloat = 16

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                Section {
                    VStack(alignment: .leading, spacing: 12) {
                        if let focus {
                            WaypointSuggestions(
                                model: suggestions,
                                offersCurrentLocation: !store.waypoints.contains(where: Waypoints.isCurrentLocation) && !location.isDenied,
                                destination: destinationArrivals(focus),
                                onCurrentLocation: { useCurrentLocation(focus) },
                                onPick: { pick($0, at: focus) },
                                onPickPlace: { pick($0, at: focus) },
                                onContact: { pickContact(at: focus) }
                            )
                            .transition(.opacity)
                        } else {
                            VStack(alignment: .leading, spacing: 12) {
                                ModeToggles(selection: store.selection, showsTimes: showsTimes, time: { store.modeTime($0) }) {
                                    store.setModeSelection($0)
                                }
                                DirectionsToolbar(store: store, onWhen: { showsTime = true }, onPreferences: { showsPreferences = true })
                            }
                            .padding(.horizontal, Self.inset)
                            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: {
                                controlsHeight = $0
                                updatePeek()
                            }
                            results
                        }
                    }
                    .padding(.top, 4)
                    .padding(.bottom, Self.inset)
                    .animation(.smooth, value: focus)
                } header: {
                    stops
                }
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .scrollEdgeEffectStyle(.hard, for: .top)
        .navigationTitle("directions.title")
        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: {
            navigationInset = $0
            updatePeek()
        }
        .sheet(isPresented: $showsTime) {
            TripTimeSheet(departureTime: store.departureTime, arriveBy: store.arriveBy) { store.setTime(departureTime: $0, arriveBy: $1) }
        }
        .sheet(item: $timeStop) { timeSheet($0.id) }
        .sheet(isPresented: $showsPreferences) { RoutingPreferencesSheet(selectedMode: store.selectedMode) }
        .onAppear(perform: open)
        #if DEBUG
        .task {
            try? await Task.sleep(for: .seconds(2))
            for part in (LaunchOptions.expand ?? "").split(separator: ",") {
                if part == "preferences" { showsPreferences = true }
                if part == "here" || part == "roam", let here = store.currentLocationStop() { store.setStop(0, here) }
                if part == "roam", let mode = freeRoamMode, await GuidanceStarter.shared.roam(mode) { router.push(.guidance) }
                if part.hasPrefix("time:"), let i = Int(part.dropFirst(5)) { timeStop = StopRef(id: i) }
                if part.hasPrefix("focus:"), let i = Int(part.dropFirst(6)) { focus = i }
                if part == "trip" {
                    while store.chosenTrip == nil, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(200)) }
                    if let trip = store.chosenTrip { open(trip) }
                }
            }
        }
        #endif
        .onDisappear(perform: leave)
        .onChange(of: store.query) { _, query in
            var next = route.directionsQuery ?? DirectionsQuery()
            next.url = query
            router.setQuery(next, for: route)
        }
        .onChange(of: labels, initial: true) { _, labels in
            if texts.count != labels.count {
                texts = labels.indices.map { $0 == focus && $0 < texts.count ? texts[$0] : labels[$0] }
                return
            }
            for index in labels.indices where focus != index { texts[index] = labels[index] }
        }
        .onChange(of: focus) { old, new in
            if let old, old < texts.count, old < labels.count { texts[old] = labels[old] }
            if let new, new < texts.count {
                edited.remove(new)
                suggestions.update(showsArrivalChoice(new) ? "" : texts[new], mode: store.selectedMode)
            } else {
                suggestions.cancel()
            }
        }
        .onChange(of: texts) { _, texts in
            guard let focus, focus < texts.count, focus < labels.count, texts[focus] != labels[focus] else { return }
            edited.insert(focus)
            suggestions.update(texts[focus], mode: store.selectedMode)
        }
        .task(id: destinationKey) { await loadDestinationArrivals() }
        .onChange(of: location.coordinates) { _, _ in
            guard let index = awaitingLocation, let here = store.currentLocationStop() else { return }
            awaitingLocation = nil
            store.setStop(index, here)
        }
        .onChange(of: store.framingRequest) { _, _ in frameTrip() }
        .onChange(of: store.loading) { _, loading in
            guard !loading, let trips = store.trips?.trips else { return }
            AccessibilityAnnouncer.announce(trips.isEmpty ? String(localized: "directions.noResults") : t("directions.tripCount", ["n": trips.count], count: trips.count))
        }
        .onChange(of: store.preferences.routing) { _, _ in store.plan() }
        .onChange(of: store.preferences.excludedModes) { _, _ in store.plan() }
        .task(id: estimateKey) {
            guard showsTimes, estimateKey != nil else { return }
            try? await Task.sleep(for: .milliseconds(400))
            guard !Task.isCancelled else { return }
            await store.estimateStops()
        }
    }

    /// From and To, pinned under the sheet's title while the trips scroll beneath.
    private var stops: some View {
        WaypointInput(
            waypoints: store.waypoints,
            texts: $texts,
            focused: $focus,
            canUseCurrentLocation: !location.isDenied,
            legRows: legRows,
            activeLeg: store.legs.activeLeg,
            onCurrentLocation: useCurrentLocation,
            onClear: { index in
                if focus == index { focus = nil }
                if store.waypoints.count > 2 { texts.remove(at: index) } else { texts[index] = "" }
                store.clearStop(index)
            },
            onSwap: { index in
                texts.swapAt(index, index + 1)
                store.swapStops(index)
            },
            onMove: { from, to in
                focus = nil
                texts.insert(texts.remove(at: from), at: to)
                store.moveStop(from: from, to: to)
            },
            onTime: { timeStop = StopRef(id: $0) },
            hasDeparture: store.departureTime != nil,
            onAddStop: addStop,
            onLeg: { store.legs.activeLeg = $0 },
            onSubmit: submit
        )
        .padding(.horizontal, Self.inset)
        .padding(.bottom, 8)
        .background(surface)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: {
            stopsHeight = $0
            updatePeek()
        }
    }

    // MARK: Results

    /// Free roam is offered while From is Current location and nothing else is set (`Directions.vue`).
    private var freeRoamMode: FreeMode? {
        guard let origin = store.waypoints.first, Waypoints.isCurrentLocation(origin),
              !store.waypoints.dropFirst().contains(where: { $0.point != nil })
        else { return nil }
        return FreeRoam.freeMode(for: store.selectedMode == SelectedMode.multi ? "driving" : store.selectedMode)
    }

    @ViewBuilder
    private var results: some View {
        if let waiting = waitingAt {
            waitingState(waiting)
        } else if store.loading {
            DirectionsLoading().transition(.opacity)
        } else if let response = store.trips, !response.trips.isEmpty {
            SwiftUI.TimelineView(.periodic(from: .now, by: TripListAdvice.tick)) { context in
                let raw = TripListAdvice.raw(response.trips, prefs: store.transitPrefs, now: context.date)
                VStack(alignment: .leading, spacing: 8) {
                    if store.plannedOffline {
                        OfflineDataNotice(text: "offlineMaps.notice.directions").padding(.horizontal, Self.inset)
                    }
                    if let warning = timezoneWarning { timezoneNotice(warning) }
                    if let crossover = TripAdvice.crossover(response.trips, now: context.date.timeIntervalSince1970 * 1000) {
                        CrossoverTip(text: TripAdviceStatus.crossoverText(crossover), iconMode: crossover.iconMode)
                            .padding(.horizontal, Self.inset)
                    }
                    TripResults(response: response, view: store.tripView, grouped: store.groupTrips,
                                advice: TripListAdvice.statuses(raw, now: context.date), onOpen: open,
                                onOpenInWindow: openInWindow)
                        .id(response.trips.map(\.id))
                }
                .onChange(of: context.date) { _, now in keepFresh(response.trips, raw: raw, now: now) }
                .onChange(of: response.trips.map(\.id)) { lastQuietPlan = .now }
            }
            .transition(.opacity)
        } else if let mode = freeRoamMode {
            VStack(spacing: 8) {
            Button {
                Task { if await GuidanceStarter.shared.roam(mode) { router.push(.guidance) } }
            } label: {
                Label(t("guidance.free.withoutDestination.\(mode.rawValue)"), systemImage: mode.symbol)
                    .font(.headline)
                    .padding(.horizontal, 6)
                    .frame(minHeight: 36)
            }
            .actionButton()
            .buttonBorderShape(.capsule)
            if let blocker = GuidanceStarter.shared.activeBlocker { LocationBlockedNotice(blocker: blocker).padding(.horizontal, 20) }
            }
            .frame(maxWidth: .infinity, minHeight: 120)
        } else if store.offline && store.hasFilledStop {
            OfflineListState(retry: { store.plan() })
        } else if store.tripsFilteredOut {
            emptyMessage("directions.noTrips")
        } else if store.trips != nil && store.hasFilledStop {
            emptyMessage("directions.noRoutes")
        }
    }

    /// A leave-now list on top and in the foreground drops missed trips at once and re-plans quietly: every 20 s while a
    /// row asks to act, else every 60 s, and straight after a miss at most every 10 s.
    private func keepFresh(_ trips: [TripOption], raw: [String: TripAdvice.Advice], now: Date) {
        guard store.departureTime == nil, scenePhase == .active, router.contentStack.last == route else { return }
        let missed = TripListAdvice.missed(raw, count: trips.count)
        if !missed.isEmpty {
            store.removeTrips(missed)
            if now.timeIntervalSince(lastMissedReplan) >= TripListAdvice.missedReplanGap {
                lastMissedReplan = now
                lastQuietPlan = now
                store.refresh()
            }
            return
        }
        if lastQuietPlan == .distantPast { lastQuietPlan = now }
        guard now.timeIntervalSince(lastQuietPlan) >= TripListAdvice.rescanInterval(raw, trips: trips, now: now) else { return }
        lastQuietPlan = now
        store.refresh()
    }

    private func emptyMessage(_ key: LocalizedStringKey) -> some View {
        Text(key)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 40)
    }

    private var timezoneWarning: TimezoneWarning? {
        guard let zone = store.trips?.waypoints.last?.place?.timezone ?? store.filledStops.last?.place?.timezone else { return nil }
        return TimezoneWarning.between(origin: TimeZone.current.identifier, destination: zone)
    }

    private func timezoneNotice(_ warning: TimezoneWarning) -> some View {
        InlineNotice(verbatim: t("directions.timezoneOffset", ["offset": warning.offsetDifferenceText]), systemImage: "clock", tint: .orange)
            .padding(.horizontal, Self.inset)
    }

    // MARK: Stops

    private var labels: [String] { store.waypoints.map(Waypoints.label) }

    private func pick(_ result: AutocompleteResult, at index: Int) {
        guard let lat = result.lat, let lng = result.lng else { return }
        store.setStop(index, Waypoint(point: Coordinates(lat: lat, lng: lng), place: SearchResults.place(from: result)))
        focus = nil
    }

    /// A contact's address, geocoded by search and named after them.
    private func pickContact(at index: Int) {
        Task {
            guard let contact = await ContactPicker.pickAddress() else { return }
            let center = map.engine?.center ?? Coordinates(lat: 0, lng: 0)
            let found = try? await SearchService.shared.autocomplete(contact.address, near: center).results
                .first { $0.type != .currentLocation && $0.lat != nil && $0.lng != nil }
            guard var result = found else {
                return BannerStore.shared.error(t("platform.contacts.notFound", ["name": contact.name.nilIfEmpty ?? contact.address]))
            }
            if !contact.name.isEmpty {
                result.title = contact.name
                result.description = contact.address
            }
            pick(result, at: index)
        }
    }

    private func useCurrentLocation(_ index: Int) {
        focus = nil
        if let here = store.currentLocationStop() {
            store.setStop(index, here)
        } else {
            awaitingLocation = index
            location.start()
        }
    }

    /// The keyboard's Route takes the first suggestion.
    private func submit() {
        if let index = focus, let first = suggestions.results.first {
            pick(first, at: index)
        } else {
            focus = nil
        }
    }

    // MARK: Lifecycle

    private func open() {
        location.start()
        map.onMapTap = { point, poi in
            let place = poi.map { poi -> Place in
                var place = Place(id: "osm/\(poi.type.rawValue)/\(poi.osmId)")
                place.name = poi.name.map { AttributedValue(value: $0, sourceId: "osm") }
                place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: point), sourceId: "osm")
                return place
            }
            store.fillFromMap(point, place: place)
        }
        map.onStopDrag = { index, point in store.moveStop(index, to: point) }
        guard !hasOpened else { return store.plan() }
        hasOpened = true
        if let query = route.directionsQuery?.url, !query.wp.isEmpty, store.filledStops.isEmpty {
            store.apply(query)
        } else {
            store.plan()
        }
    }

    /// Leaving for anywhere but a trip page clears the stops, the trips and their drawing.
    private func leave() {
        map.onMapTap = nil
        map.onStopDrag = nil
        guard !router.contentStack.contains(route) else { return }
        store.clearTrip()
        hasOpened = false
    }

    /// A stored copy of the trip, so the new window opens it as planned here rather than planning again.
    private func openInWindow(_ trip: TripOption) {
        let url = store.query
        Task {
            var query = DirectionsQuery(url: url, sig: trip.signature)
            query.pt = await store.snapshot(trip, query: url)
            WindowOpener.open(.trip(id: trip.id, query: query))
        }
    }

    private func open(_ trip: TripOption) {
        if store.choose(trip) { return }
        guard let trip = store.legs.isActive ? store.journey : trip else { return }
        TripOpener.open(trip, store: store)
    }

    // MARK: Travel times and map

    private var showsTimes: Bool { AuthStore.shared.hasPermission(.only(.premiumNavigation)) }

    private var estimateKey: String? {
        guard let key = store.stopsTravelKey else { return nil }
        return "\(key)|\(store.selectedMode)|\(showsTimes)"
    }

    /// Fits the drawn trip and its stops above the sheet, unless the map already shows them well.
    private func frameTrip() {
        guard let trip = store.chosenTrip,
              let bounds = TripBounds.bounds(lines: trip.segments.map(\.geometry), stops: store.filledStops.compactMap(\.point))
        else { return }
        map.frame(bounds, maxZoom: 19)
    }

    /// The peek shows the stops under the sheet's chrome.
    private func updatePeek() {
        guard map.screenHeight > 0, navigationInset > 0, stopsHeight > 0 else { return }
        let controls = focus == nil && controlsHeight > 0 ? controlsHeight + 4 + 12 : 0
        let peek = SheetPeek.height(content: navigationInset + stopsHeight + controls + 12, bottomInset: UIApplication.shared.windowBottomInset,
                                    screenHeight: map.screenHeight, usesCard: map.isWide)
        if sheets.measuredPeek[route] != peek { sheets.measuredPeek[route] = peek }
    }

    // MARK: Stops in between (14d)

    private func addStop() {
        texts.append("")
        focus = store.addStop()
    }

    /// Under each stop a multi-stop trip reaches, the leg arriving at it.
    private var legRows: [WaypointInput.LegRow?] {
        guard store.legs.isActive else { return [] }
        let plans = store.legs.plans
        var leg = -1
        return store.waypoints.map { waypoint in
            guard waypoint.point != nil else { return nil }
            defer { leg += 1 }
            guard leg >= 0, leg < plans.count else { return nil }
            let plan = plans[leg]
            if let pick = plan.pick {
                return .init(index: leg, status: TripDisplay.timeRange(pick.startTime, pick.endTime), chips: TripChips.chips(pick.chipSegments))
            }
            let key = switch plan.status {
            case .waiting: "directions.legs.whenReady"
            case .failed: "directions.noTrips"
            default: "directions.legs.planning"
            }
            return .init(index: leg, status: String(localized: String.LocalizationValue(key)), chips: [])
        }
    }

    /// The stop the active leg leaves from, while nothing says when the rider leaves it.
    private var waitingAt: String? {
        let legs = store.legs
        guard legs.activeLeg < legs.plans.count, legs.plans[legs.activeLeg].status == .waiting else { return nil }
        let stops = store.filledStops
        guard legs.activeLeg < stops.count else { return nil }
        return Waypoints.label(stops[legs.activeLeg]).nilIfEmpty ?? String(localized: "directions.currentLocation")
    }

    /// Leaving now only once the rider can be there.
    private var canLeaveNow: Bool {
        let legs = store.legs
        guard legs.activeLeg > 0, legs.activeLeg - 1 < legs.plans.count, let arrival = legs.plans[legs.activeLeg - 1].pick?.endTime
        else { return true }
        return arrival <= .now
    }

    private func waitingState(_ place: String) -> some View {
        ContentUnavailableView {
            Label { Text(verbatim: t("directions.legs.waitingTitle", ["place": place])) } icon: { Image(systemName: "clock") }
        } description: {
            Text("directions.legs.waitingBody")
        } actions: {
            if canLeaveNow {
                Button("directions.legs.leaveNow") { store.leaveNow(store.legs.activeLeg) }
                    .actionButton(.primary)
            }
            Button("directions.legs.setTime", systemImage: "clock") {
                let stops = store.waypoints.indices.filter { store.waypoints[$0].point != nil }
                if store.legs.activeLeg < stops.count { timeStop = StopRef(id: stops[store.legs.activeLeg]) }
            }
            .actionButton()
        }
        .frame(minHeight: 240)
        .transition(.opacity)
    }

    private func timeSheet(_ index: Int) -> some View {
        let constraints = store.constraints
        let windows = LegSchedule.stopWindows(store.journey, constraints)
        let handoffs = LegSchedule.handoffTimes(store.journey)
        let at = { (i: Int) in constraints.indices.contains(i) ? constraints[i] : nil }
        return StopTimeSheet(
            role: WaypointTime.role(index, count: store.waypoints.count),
            constraint: at(index),
            previous: at(index - 1),
            next: at(index + 1),
            arrivesAt: handoffs[index],
            window: windows.indices.contains(index) ? windows[index] : StopWindow(),
            label: index < texts.count ? texts[index] : ""
        ) { store.setConstraint(index, $0) }
    }

    // MARK: Arrival points

    private var destinationIndex: Int? {
        guard let last = store.waypoints.lastIndex(where: { $0.point != nil }), last > 0 else { return nil }
        return last
    }

    private var destinationKey: String {
        guard let index = destinationIndex, let target = ArrivalPoints.target(store.waypoints[index]) else { return "" }
        return "\(target.id ?? "")|\(target.lat),\(target.lng)|\(store.selectedMode)"
    }

    private func loadDestinationArrivals() async {
        guard let index = destinationIndex, let target = ArrivalPoints.target(store.waypoints[index]) else {
            return destination.clear()
        }
        await destination.load(target, mode: store.selectedMode)
    }

    /// An untouched destination lists where to arrive at its place instead of searching for its own name.
    private func showsArrivalChoice(_ index: Int) -> Bool {
        index == destinationIndex && !destination.points.isEmpty && !edited.contains(index)
    }

    private func destinationArrivals(_ index: Int) -> WaypointSuggestions.Destination? {
        guard showsArrivalChoice(index), let parent = destination.parent else { return nil }
        return .init(parent: parent, points: destination.points, selectedId: store.waypoints[index].place?.id)
    }

    private func pick(_ place: Place, at index: Int) {
        guard let center = place.geometry?.value.center else { return }
        store.setStop(index, Waypoint(point: center, place: place))
        focus = nil
    }
}

/// A stop's index, for presenting its time sheet.
private struct StopRef: Identifiable {
    let id: Int
}
