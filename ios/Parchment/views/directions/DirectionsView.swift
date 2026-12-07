import SwiftUI

/// `Directions.vue`, presented as Maps' directions card: the stops pinned at the top, then the modes, the toolbar and
/// the trips. While a stop is being typed, its suggestions replace the trips.
struct DirectionsView: View {
    let route: AppRoute

    @State private var texts = ["", ""]
    @State private var focus: Int?
    @State private var suggestions = WaypointSuggestionsModel()
    @State private var showsTime = false
    @State private var hasOpened = false
    /// A stop waiting for the first fix to become Current location.
    @State private var awaitingLocation: Int?
    @State private var navigationInset: CGFloat = 0
    @State private var stopsHeight: CGFloat = 0
    @State private var lastQuietPlan = Date.distantPast
    @State private var lastMissedReplan = Date.distantPast
    @Environment(\.locale) private var locale
    @Environment(\.scenePhase) private var scenePhase

    private let store = DirectionsStore.shared
    private let location = LocationService.shared
    private let map = MapStore.shared
    private let sheets = SheetStore.shared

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
                                onCurrentLocation: { useCurrentLocation(focus) },
                                onPick: { pick($0, at: focus) }
                            )
                            .transition(.opacity)
                        } else {
                            ModeToggles(selection: store.selection, showsTimes: showsTimes, time: { store.modeTime($0) }) {
                                store.setModeSelection($0)
                            }
                            .padding(.horizontal, Self.inset)
                            DirectionsToolbar(store: store) { showsTime = true }
                                .padding(.horizontal, Self.inset)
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
        .presentationBackground(Color(.systemBackground))
        .navigationTitle("directions.title")
        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: {
            navigationInset = $0
            updatePeek()
        }
        .sheet(isPresented: $showsTime) {
            TripTimeSheet(departureTime: store.departureTime, arriveBy: store.arriveBy) { store.setTime(departureTime: $0, arriveBy: $1) }
        }
        .onAppear(perform: open)
        .onDisappear(perform: leave)
        .onChange(of: store.query) { _, query in
            var next = route.directionsQuery ?? DirectionsQuery()
            next.url = query
            Router.shared.setQuery(next, for: route)
        }
        .onChange(of: labels, initial: true) { _, labels in
            for index in labels.indices where focus != index { texts[index] = labels[index] }
        }
        .onChange(of: focus) { old, new in
            if let old, old < texts.count { texts[old] = labels[old] }
            if let new { suggestions.update(texts[new]) } else { suggestions.cancel() }
        }
        .onChange(of: texts) { _, texts in
            guard let focus, texts[focus] != labels[focus] else { return }
            suggestions.update(texts[focus])
        }
        .onChange(of: location.coordinates) { _, _ in
            guard let index = awaitingLocation, let here = store.currentLocationStop() else { return }
            awaitingLocation = nil
            store.setStop(index, here)
        }
        .onChange(of: store.framingRequest) { _, _ in frameTrip() }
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
            onCurrentLocation: useCurrentLocation,
            onClear: { index in
                texts[index] = ""
                store.clearStop(index)
            },
            onSwap: { store.swapStops() },
            onSubmit: submit
        )
        .padding(.horizontal, Self.inset)
        .padding(.bottom, 8)
        .background(Color(.systemBackground))
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: {
            stopsHeight = $0
            updatePeek()
        }
    }

    // MARK: Results

    @ViewBuilder
    private var results: some View {
        if store.loading {
            DirectionsLoading().transition(.opacity)
        } else if let response = store.trips, !response.trips.isEmpty {
            SwiftUI.TimelineView(.periodic(from: .now, by: TripListAdvice.tick)) { context in
                let raw = TripListAdvice.raw(response.trips, prefs: store.transitPrefs, now: context.date)
                VStack(alignment: .leading, spacing: 8) {
                    if let warning = timezoneWarning { timezoneNotice(warning) }
                    if let crossover = TripAdvice.crossover(response.trips, now: context.date.timeIntervalSince1970 * 1000) {
                        CrossoverTip(text: TripAdviceStatus.crossoverText(crossover), iconMode: crossover.iconMode)
                            .padding(.horizontal, Self.inset)
                    }
                    TripResults(response: response, view: store.tripView, grouped: store.groupTrips,
                                advice: TripListAdvice.statuses(raw, now: context.date), onOpen: open)
                        .id(response.trips.map(\.id))
                }
                .onChange(of: context.date) { _, now in keepFresh(response.trips, raw: raw, now: now) }
                .onChange(of: response.trips.map(\.id)) { lastQuietPlan = .now }
            }
            .transition(.opacity)
        } else if store.offline && store.hasFilledStop {
            ContentUnavailableView {
                Label("offline.emptyState.title", systemImage: "wifi.slash")
            } actions: {
                Button("offline.retry") { store.plan() }.buttonStyle(.bordered)
            }
        } else if store.tripsFilteredOut {
            emptyMessage("directions.noTrips")
        } else if store.trips != nil && store.hasFilledStop {
            emptyMessage("directions.noRoutes")
        }
    }

    /// A leave-now list on top and in the foreground drops missed trips at once and re-plans quietly: every 20 s while a
    /// row asks to act, else every 60 s, and straight after a miss at most every 10 s.
    private func keepFresh(_ trips: [TripOption], raw: [String: TripAdvice.Advice], now: Date) {
        guard store.departureTime == nil, scenePhase == .active, Router.shared.contentStack.last == route else { return }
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
        Label(t("directions.timezoneOffset", ["offset": warning.offsetDifferenceText]), systemImage: "clock")
            .font(.footnote)
            .foregroundStyle(.orange)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.orange.opacity(0.12), in: .rect(cornerRadius: 10, style: .continuous))
            .padding(.horizontal, Self.inset)
    }

    // MARK: Stops

    private var labels: [String] { store.waypoints.map(Waypoints.label) }

    private func pick(_ result: AutocompleteResult, at index: Int) {
        guard let lat = result.lat, let lng = result.lng else { return }
        store.setStop(index, Waypoint(point: Coordinates(lat: lat, lng: lng), place: SearchResults.place(from: result)))
        focus = nil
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
        guard !Router.shared.contentStack.contains(route) else { return }
        store.clearTrip()
        hasOpened = false
    }

    private func open(_ trip: TripOption) {
        store.selectTrip(trip.id)
        let url = store.query
        var query = DirectionsQuery(url: url, sig: trip.signature)
        let page = AppRoute.trip(id: trip.id, query: query)
        Router.shared.push(page)
        Task {
            guard let token = await store.snapshot(trip, query: url) else { return }
            query.pt = token
            Router.shared.setQuery(query, for: page)
        }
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
        let cover = min(map.contentSheetCover, map.screenHeight / 2)
        guard !TripBounds.fillsView(bounds, view: map.engine?.visibleBounds(sheetCover: cover)) else { return }
        map.engine?.frame(.fit(bounds, maxZoom: 19, duration: 1), sheetCover: cover)
    }

    /// The peek shows the stops under the sheet's chrome.
    private func updatePeek() {
        let half = map.screenHeight / 2
        guard half > 0, navigationInset > 0, stopsHeight > 0 else { return }
        let bottom = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.bottom ?? 0
        let peek = min((navigationInset + stopsHeight + 12 - bottom).rounded(), half - 24)
        if sheets.measuredPeek[route] != peek { sheets.measuredPeek[route] = peek }
    }
}
