import CarPlay
import MapKit
import OSLog
import ParchmentKit
import UIKit

/// The CarPlay app (14h-a): the map template at the root with Search and Places, the trip preview, and guidance through
/// `CarGuidance`. Everything it shows comes from the phone's stores; it opens no dialogs of its own.
@MainActor
final class CarApp: NSObject {
    private let interface: CPInterfaceController
    private let window: CPWindow
    let map: CarMapController
    private let root = CPMapTemplate()
    private let guidance: CarGuidance
    private let planner = CarPlanner.shared
    private let store = GuidanceStore.shared

    private var observing = true
    private var parkingApproach: ParkingDestination?
    private var preview: (place: CarPlace, choices: [CarRouteChoice], trip: CPTrip)?
    private var planning: Task<Void, Never>?
    private var searching: Task<Void, Never>?
    private var searchResults: [CarPlace] = []
    private var searchQuery = ""
    private var replan: (offer: CarTrips.Offer, alert: CPAlertTemplate)?
    private var dismissedReplans: Set<String> = []
    private static let log = Logger(subsystem: "app.parchment", category: "car")

    init(interface: CPInterfaceController, window: CPWindow, dark: Bool) {
        self.interface = interface
        self.window = window
        map = CarMapController(dark: dark)
        guidance = CarGuidance(template: root, map: map)
        super.init()
        window.rootViewController = map
        root.mapDelegate = self
        root.automaticallyHidesNavigationBar = false
        root.guidanceBackgroundColor = CarGuidance.cardColor
        root.tripEstimateStyle = dark ? .dark : .light
        guidance.onGuidingChange = { [weak self] _ in self?.refreshButtons() }
        map.onFollowingChange = { [weak self] in self?.refreshMapButtons() }
        interface.delegate = self
        interface.setRootTemplate(root, animated: false) { _, _ in }
        refreshButtons()
        refreshMapButtons()
        observeGuidance()
        Task { await AuthBootstrap.shared.accountChanged() }
        #if DEBUG
        if let (point, name) = LaunchOptions.carDestination {
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(4))
                self?.choose(CarPlace(id: "launch", title: name, coordinates: point))
            }
        }
        #endif
    }

    func disconnect() {
        observing = false
        planning?.cancel()
        searching?.cancel()
        map.tearDown()
    }

    func setDark(_ dark: Bool) {
        map.setDark(dark)
        root.tripEstimateStyle = dark ? .dark : .light
    }

    /// The car's controls cover the map's edges; the camera keeps the puck and routes clear of them.
    func layoutChanged() {
        let guide = window.mapButtonSafeAreaLayoutGuide.layoutFrame
        let bounds = window.bounds
        guard bounds.width > 0, !guide.isEmpty else { return }
        map.stableInsets = UIEdgeInsets(top: guide.minY, left: guide.minX, bottom: bounds.height - guide.maxY, right: bounds.width - guide.maxX)
    }

    // MARK: Guidance state

    private func observeGuidance() {
        guard observing else { return }
        withObservationTracking {
            _ = store.session
            _ = store.summary
            _ = store.status
            _ = store.isOffRoute
            _ = store.isLocationOff
            _ = store.turnAround
            _ = store.lanesAhead
            _ = ParkingStore.shared.isOffered
            _ = ParkingStore.shared.approach
            _ = store.roam
            _ = AlternativeRoutesStore.shared.offer
            _ = GuidanceSettingsStore.shared.guidance
            _ = CarStore.shared.pendingPreview
            _ = DirectionsStore.shared.drawnTrip
            _ = RoutePreviewStore.shared.route
        } onChange: { [weak self] in
            Task { @MainActor in self?.observeGuidance() }
        }
        guidance.update()
        let approach = ParkingStore.shared.approach
        if parkingApproach != approach {
            parkingApproach = approach
            if let approach {
                Task {
                    if ParkingStore.shared.approach == approach { await ParkingStore.shared.find() }
                }
            }
        }
        refreshButtons()
        updateReplan()
        if !guidance.isGuiding, let place = CarStore.shared.takePendingPreview() { choose(place) }
    }

    // MARK: Trips that aren't drives

    /// The phone's trip when it isn't a drive: the car offers driving directions to the same place instead.
    private var replanOffer: CarTrips.Offer? {
        let preview = RoutePreviewStore.shared
        let trip = CarTrips.phoneTrip(
            guiding: store.session?.segments,
            previewing: preview.route == nil ? nil : preview.trip.map { LegNavigation.segments($0, legIndex: preview.legIndex) },
            planned: DirectionsStore.shared.drawnTrip?.segments)
        return CarTrips.offer(trip, dismissed: dismissedReplans, unnamed: t("guidance.car.replan.unnamed"))
    }

    private func updateReplan() {
        let offer = replanOffer
        if let shown = replan, shown.offer != offer {
            replan = nil
            interface.dismissTemplate(animated: true) { _, _ in }
        }
        guard let offer, replan == nil, interface.presentedTemplate == nil else { return }
        let drive = CPAlertAction(title: t("guidance.car.replan.accept"), style: .default) { [weak self] _ in self?.closeReplan(offer, drive: true) }
        let dismiss = CPAlertAction(title: t("guidance.car.replan.dismiss"), style: .cancel) { [weak self] _ in self?.closeReplan(offer, drive: false) }
        let alert = CPAlertTemplate(titleVariants: [t("guidance.car.replan.title", ["place": offer.place.title])], actions: [drive, dismiss])
        replan = (offer, alert)
        interface.presentTemplate(alert, animated: true) { _, _ in }
    }

    /// Either answer keeps the offer from coming back for this trip; Drive plans the drive and starts it at once.
    private func closeReplan(_ offer: CarTrips.Offer, drive: Bool) {
        dismissedReplans.insert(offer.key)
        replan = nil
        interface.dismissTemplate(animated: true) { _, _ in }
        if drive { choose(offer.place, startWhenPlanned: true) }
    }

    // MARK: Buttons

    private func refreshButtons() {
        if root.isPanningInterfaceVisible {
            root.leadingNavigationBarButtons = []
            root.trailingNavigationBarButtons = [CPBarButton(title: t("general.done")) { [weak self] _ in
                self?.root.dismissPanningInterface(animated: true)
            }]
        } else if guidance.isGuiding, let mode = store.session?.mode {
            let muted = store.voice?.isMuted(mode) ?? false
            let end = CPBarButton(title: t("guidance.exitShort")) { [weak self] _ in self?.guidance.endFromCar() }
            let mute = CPBarButton(title: t(muted ? "guidance.background.unmute" : "guidance.background.mute")) { [weak self] _ in
                GuidanceSettingsStore.shared.toggleMute(mode)
                self?.refreshButtons()
            }
            root.leadingNavigationBarButtons = ParkingStore.shared.isOffered ? [
                CPBarButton(title: t("guidance.menu.parking")) { [weak self] _ in self?.openParking() }
            ] : []
            root.trailingNavigationBarButtons = [mute, end]
        } else {
            root.leadingNavigationBarButtons = []
            root.trailingNavigationBarButtons = [
                CPBarButton(image: Self.symbol("magnifyingglass")) { [weak self] _ in self?.openSearch() },
                CPBarButton(title: t("guidance.car.places")) { [weak self] _ in self?.openPlaces() },
            ]
        }
    }

    private func openParking() {
        let parking = ParkingStore.shared
        guard parking.isOffered, let destination = parking.approach else { return }
        let items = parking.options.prefix(CPListTemplate.maximumItemCount).map { option in
            let title = option.name ?? t("guidance.parking.kinds.\(option.kind.rawValue)")
            let item = CPListItem(text: title, detailText: [option.address, DurationFormat.long(option.walkSeconds)].compactMap { $0 }.joined(separator: " · "))
            item.handler = { [weak self] _, done in
                Task { @MainActor in
                    defer { done() }
                    guard parking.parking == nil, parking.isOffered, parking.approach == destination else { return }
                    if await parking.park(option, label: title) {
                        self?.interface.popToRootTemplate(animated: true) { _, _ in }
                    }
                }
            }
            return item
        }
        let list = CPListTemplate(title: t("guidance.menu.parking"), sections: [CPListSection(items: items)])
        interface.pushTemplate(list, animated: true) { _, _ in }
    }

    private func refreshMapButtons() {
        root.mapButtons = CarCamera.buttons(following: map.isFollowing, panning: root.isPanningInterfaceVisible).map(mapButton)
    }

    private func mapButton(_ kind: CarMapButton) -> CPMapButton {
        let (symbol, label, action): (String, String, () -> Void) = switch kind {
        case .view: (map.viewMode.systemImage, t("guidance.camera.modes.\(map.viewMode.rawValue)"), { [weak self] in
            self?.map.toggleView()
            self?.refreshMapButtons()
        })
        case .recenter: ("location.fill", t("guidance.camera.resume"), { [weak self] in self?.map.recenter() })
        case .pan: ("arrow.up.and.down.and.arrow.left.and.right", t("guidance.car.pan"), { [weak self] in
            self?.root.showPanningInterface(animated: true)
            self?.refreshPanning()
        })
        case .zoomIn: ("plus.magnifyingglass", t("map.controls.zoomIn"), { [weak self] in self?.map.zoom(by: 1) })
        case .zoomOut: ("minus.magnifyingglass", t("map.controls.zoomOut"), { [weak self] in self?.map.zoom(by: -1) })
        }
        let button = CPMapButton { _ in action() }
        button.image = Self.symbol(symbol)
        button.accessibilityLabel = label
        return button
    }

    private static func symbol(_ name: String) -> UIImage {
        UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 20, weight: .semibold)) ?? UIImage()
    }

    // MARK: Places

    private var library: CarPlaces.Library {
        guard AuthStore.shared.isSignedIn else { return .signedOut }
        return IdentityStore.shared.keys == nil ? .locked : .open
    }

    private func openPlaces() {
        let collections = CollectionsStore.shared.collections.filter { !$0.locked }.map {
            CarPlaces.Collection(id: $0.id, name: CollectionDisplay.title($0), look: CollectionDisplay.icon($0))
        }
        let frequents = CarPlaces.frequents(BookmarksStore.shared.bookmarks)
        let sections = CarPlaces.sections(library: library, frequents: frequents, recents: CarPlaces.recents(RecentsStore.shared.places.entries),
                                          collections: collections)
        let template = CPListTemplate(title: t("guidance.car.places"), sections: sections.prefix(CPListTemplate.maximumSectionCount).map(listSection))
        interface.pushTemplate(template, animated: true) { _, _ in }
        template.trailingNavigationBarButtons = [
            CPBarButton(image: Self.symbol("clock")) { [weak self] _ in self?.openHistory() }
        ]
        fillDriveTimes(frequents, in: template)
    }

    private func openHistory() {
        let store = RecentsStore.shared
        let entries = RecentItem.merged(searches: store.searches.entries.filter { $0.kind != .ask },
                                        places: store.places.entries.filter { !$0.isTransitLine && $0.coordinates != nil })
        let rows = entries.prefix(CPListTemplate.maximumItemCount).map { entry in
            let row = CPListItem(text: entry.label, detailText: t("recents.remove"))
            row.handler = { [weak self] _, done in
                self?.confirmRemoval(entry.label, ids: [entry.identity])
                done()
            }
            return row
        }
        let list = CPListTemplate(title: t("general.recents"), sections: [CPListSection(items: rows)])
        list.emptyViewTitleVariants = [t("recents.empty")]
        if !entries.isEmpty {
            list.trailingNavigationBarButtons = [
                CPBarButton(title: t("recents.clear")) { [weak self] _ in
                    self?.confirmRemoval(t("recents.clear"), ids: entries.map(\.identity))
                }
            ]
        }
        interface.pushTemplate(list, animated: true) { _, _ in }
    }

    private func confirmRemoval(_ title: String, ids: [String]) {
        let remove = CPAlertAction(title: t(ids.count == 1 ? "recents.remove" : "recents.clear"), style: .destructive) { [weak self] _ in
            for id in ids { RecentsStore.shared.forget(id) }
            self?.interface.dismissTemplate(animated: true) { [weak self] _, _ in
                self?.interface.popToRootTemplate(animated: true) { _, _ in }
            }
        }
        let cancel = CPAlertAction(title: t("general.cancel"), style: .cancel) { [weak self] _ in
            self?.interface.dismissTemplate(animated: true) { _, _ in }
        }
        interface.presentTemplate(CPAlertTemplate(titleVariants: [title], actions: [remove, cancel]), animated: true) { _, _ in }
    }

    private func listSection(_ section: CarPlaces.Section) -> CPListSection {
        let limit = CPListTemplate.maximumItemCount
        switch section {
        case .frequents(let places):
            return CPListSection(items: places.prefix(limit).map { placeItem($0) }, header: t("layers.savedPlaces.frequents"), sectionIndexTitle: nil)
        case .recents(let places):
            return CPListSection(items: places.prefix(limit).map { placeItem($0) }, header: t("general.recents"), sectionIndexTitle: nil)
        case .collections(let collections):
            let items = collections.prefix(limit).map { collection in
                let item = CPListItem(text: collection.name, detailText: nil, image: nil, accessoryImage: nil, accessoryType: .disclosureIndicator)
                item.handler = { [weak self] _, done in
                    self?.openCollection(collection)
                    done()
                }
                return item
            }
            return CPListSection(items: items, header: t("layers.savedPlaces.group"), sectionIndexTitle: nil)
        case .message(let text):
            return CPListSection(items: [CPListItem(text: text, detailText: nil)])
        }
    }

    private func openCollection(_ collection: CarPlaces.Collection) {
        let places = BookmarksStore.shared.inCollection(collection.id).compactMap(CarPlaces.place)
        let items = places.prefix(CPListTemplate.maximumItemCount).map { placeItem($0) }
        let sections = items.isEmpty ? [CPListSection(items: [CPListItem(text: t("guidance.car.browse.empty"), detailText: nil)])]
                                     : [CPListSection(items: Array(items))]
        interface.pushTemplate(CPListTemplate(title: collection.name, sections: sections), animated: true) { _, _ in }
    }

    private func placeItem(_ place: CarPlace, detail: String? = nil) -> CPListItem {
        let item = CPListItem(text: place.title, detailText: detail ?? subtitle(place))
        item.userInfo = place.id
        item.handler = { [weak self] _, done in
            self?.choose(place)
            done()
        }
        return item
    }

    /// The address or category, with the straight-line distance from here.
    private func subtitle(_ place: CarPlace) -> String? {
        let distance = planner.here.map { here in
            DistanceFormat.format(meters: Geodesy.distanceMeters(here, place.coordinates), units: AppStore.shared.unitSystem)
        }
        let parts = [place.subtitle, distance].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    /// Frequents gain "{duration} drive" as each plan comes back.
    private func fillDriveTimes(_ places: [CarPlace], in template: CPListTemplate) {
        Task { [weak self, weak template] in
            for place in places.prefix(CPListTemplate.maximumItemCount) {
                guard let self, let seconds = await self.planner.driveTime(to: place) else { continue }
                let item = template?.sections.first?.items.compactMap { $0 as? CPListItem }.first { $0.userInfo as? String == place.id }
                let drive = t("guidance.car.driveTime", ["duration": DurationFormat.long(seconds)])
                item?.setDetailText([drive, self.subtitle(place)].compactMap { $0 }.joined(separator: " · "))
            }
        }
    }

    // MARK: Search

    private func openSearch() {
        let search = CPSearchTemplate()
        search.delegate = self
        interface.pushTemplate(search, animated: true) { _, _ in }
    }

    private func recentSearchItems(_ query: String) -> [CPListItem] {
        let store = RecentsStore.shared
        let searches = store.searches.entries.filter { $0.kind != .ask }
        let places = store.places.entries
        let recent = query.isEmpty ? RecentItem.merged(searches: searches, places: places)
            : RecentItem.matching(query, searches: searches, places: places)
        let limit = query.isEmpty ? CPListTemplate.maximumItemCount : min(3, CPListTemplate.maximumItemCount / 2)
        var items: [CPListItem] = []
        for entry in recent {
            if items.count >= limit { break }
            switch entry {
            case .place(let row):
                guard let place = CarPlaces.recents([row]).first else { continue }
                let item = placeItem(place)
                item.userInfo = place
                items.append(item)
            case .search(let row):
                let item = CPListItem(text: row.query, detailText: nil, image: Self.symbol("clock"))
                item.userInfo = row
                items.append(item)
            }
        }
        return items
    }

    // MARK: Preview

    /// The trip preview for `place`; `startWhenPlanned` starts the fastest drive at once.
    private func choose(_ place: CarPlace, startWhenPlanned: Bool = false) {
        interface.popToRootTemplate(animated: true) { _, _ in }
        let recents = RecentsStore.shared
        var row = recents.places.entries.first { $0.id == place.id }?.row ?? [:]
        row["id"] = .string(place.id)
        row["title"] = .string(place.title)
        row["lat"] = .number(place.coordinates.lat)
        row["lng"] = .number(place.coordinates.lng)
        row["at"] = .number(Date.now.timeIntervalSince1970 * 1000)
        if let subtitle = place.subtitle { row["subtitle"] = .string(subtitle) }
        recents.record(place: RecentPlaceEntry(row))
        planning?.cancel()
        root.hideTripPreviews()
        planning = Task { [weak self] in await self?.plan(place, startWhenPlanned: startWhenPlanned) }
    }

    private func plan(_ place: CarPlace, startWhenPlanned: Bool) async {
        let trips: [TripOption]
        do {
            trips = try await planner.plan(to: place)
        } catch CarPlanner.Failure.offline {
            return showPreviewMessage(t("guidance.car.preview.offline"), place: place)
        } catch CarPlanner.Failure.noLocation {
            return showPreviewMessage(t("guidance.car.permission.location"), place: place)
        } catch {
            guard !Task.isCancelled else { return }
            Self.log.error("Car plan failed: \(String(describing: error), privacy: .public)")
            return showPreviewMessage(t("directions.noRoutes"), place: place)
        }
        guard !Task.isCancelled else { return }
        let choices = CarRoutes.choices(trips, metric: AppStore.shared.unitSystem == .metric)
        guard !choices.isEmpty else { return showPreviewMessage(t("directions.noRoutes"), place: place) }
        let routeChoices = choices.enumerated().map { index, choice in
            let route = CPRouteChoice(summaryVariants: [choice.via ?? choice.summary].compactMap { $0 },
                                      additionalInformationVariants: [choice.comparison],
                                      selectionSummaryVariants: [choice.summary])
            route.userInfo = index
            return route
        }
        let trip = CPTrip(origin: MKMapItem.forCurrentLocation(), destination: Self.mapItem(place), routeChoices: routeChoices)
        preview = (place, choices, trip)
        root.showTripPreviews([trip], textConfiguration: textConfiguration)
        map.showPreview(choices.map { CarRoutes.line($0.trip) }, selected: 0)
        if startWhenPlanned { return start(choices[0]) }
        #if DEBUG
        if LaunchOptions.carStart, !LaunchOptions.consumed("car-start") {
            try? await Task.sleep(for: .seconds(3))
            start(choices[0])
        }
        #endif
    }

    private func showPreviewMessage(_ text: String, place: CarPlace) {
        preview = nil
        root.hideTripPreviews()
        let alert = CPNavigationAlert(titleVariants: [text], subtitleVariants: [place.title], image: nil,
                                      primaryAction: CPAlertAction(title: t("guidance.arrival.done"), style: .default) { _ in },
                                      secondaryAction: nil, duration: 0)
        root.present(navigationAlert: alert, animated: true)
    }

    private var textConfiguration: CPTripPreviewTextConfiguration {
        CPTripPreviewTextConfiguration(startButtonTitle: t("guidance.start"), additionalRoutesButtonTitle: t("guidance.alternatives.title"),
                                       overviewButtonTitle: t("guidance.preview.overview"))
    }

    private static func mapItem(_ place: CarPlace) -> MKMapItem {
        let item = MKMapItem(location: CLLocation(latitude: place.coordinates.lat, longitude: place.coordinates.lng), address: nil)
        item.name = place.title
        return item
    }

    /// Start runs the phone's own path: the permission flow, then guidance, and the phone opens on it.
    private func start(_ choice: CarRouteChoice) {
        guidance.startingTrip = preview?.trip
        Task { [weak self] in
            guard let self else { return }
            if await GuidanceStarter.shared.start(trip: choice.trip, legIndex: 0) {
                WindowRegistry.shared.guidanceScope.router.push(.guidance)
                return
            }
            let key = GuidanceStarter.shared.blocker == .precise ? "guidance.car.permission.precise" : "guidance.car.permission.location"
            self.root.present(navigationAlert: CPNavigationAlert(
                titleVariants: [t(key)], subtitleVariants: [], image: nil,
                primaryAction: CPAlertAction(title: t("guidance.arrival.done"), style: .default) { _ in },
                secondaryAction: nil, duration: 8), animated: true)
        }
    }
}

extension CarApp: CPMapTemplateDelegate {
    func mapTemplate(_ mapTemplate: CPMapTemplate, selectedPreviewFor trip: CPTrip, using routeChoice: CPRouteChoice) {
        guard let preview, let index = routeChoice.userInfo as? Int else { return }
        map.showPreview(preview.choices.map { CarRoutes.line($0.trip) }, selected: index)
    }

    func mapTemplate(_ mapTemplate: CPMapTemplate, startedTrip trip: CPTrip, using routeChoice: CPRouteChoice) {
        guard let preview, let index = routeChoice.userInfo as? Int, preview.choices.indices.contains(index) else { return }
        start(preview.choices[index])
    }

    func mapTemplateDidCancelNavigation(_ mapTemplate: CPMapTemplate) {
        guidance.endFromCar()
    }

    func mapTemplateShouldProvideNavigationMetadata(_ mapTemplate: CPMapTemplate) -> Bool { true }

    func mapTemplateDidShowPanningInterface(_ mapTemplate: CPMapTemplate) { refreshPanning() }
    func mapTemplateDidDismissPanningInterface(_ mapTemplate: CPMapTemplate) { refreshPanning() }

    private func refreshPanning() {
        map.panEnded()
        refreshButtons()
        refreshMapButtons()
    }

    func mapTemplate(_ mapTemplate: CPMapTemplate, panWith direction: CPMapTemplate.PanDirection) { map.pan(direction) }
    func mapTemplate(_ mapTemplate: CPMapTemplate, panBeganWith direction: CPMapTemplate.PanDirection) { map.panBegan(direction) }
    func mapTemplate(_ mapTemplate: CPMapTemplate, panEndedWith direction: CPMapTemplate.PanDirection) { map.panEnded() }

    func mapTemplateDidBeginPanGesture(_ mapTemplate: CPMapTemplate) { map.dragBegan() }
    func mapTemplate(_ mapTemplate: CPMapTemplate, didUpdatePanGestureWithTranslation translation: CGPoint, velocity: CGPoint) {
        map.drag(translation)
    }
    func mapTemplate(_ mapTemplate: CPMapTemplate, didEndPanGestureWithVelocity velocity: CGPoint) { map.dragEnded(velocity: velocity) }

    func mapTemplateDidBeginZoomGesture(_ mapTemplate: CPMapTemplate) { map.pinchBegan() }
    func mapTemplate(_ mapTemplate: CPMapTemplate, didUpdateZoomGestureWithCenter center: CGPoint, scale: CGFloat, velocity: CGFloat) {
        map.pinch(scale: scale)
    }
    func mapTemplate(_ mapTemplate: CPMapTemplate, didEndZoomGestureWithVelocity velocity: CGFloat) { map.pinchEnded() }

    func mapTemplate(_ mapTemplate: CPMapTemplate, didDismiss navigationAlert: CPNavigationAlert,
                     dismissalContext: CPNavigationAlert.DismissalContext) {
        guidance.alertDismissed(navigationAlert, byUser: dismissalContext == .userDismissed)
    }
}

extension CarApp: CPInterfaceControllerDelegate {
    func templateDidDisappear(_ aTemplate: CPTemplate, animated: Bool) {}

    func templateWillAppear(_ aTemplate: CPTemplate, animated: Bool) {
        if aTemplate === root, preview == nil, !guidance.isGuiding { map.clearPreview() }
    }
}

extension CarApp: CPSearchTemplateDelegate {
    func searchTemplate(_ searchTemplate: CPSearchTemplate, updatedSearchText searchText: String,
                        completionHandler: @escaping ([CPListItem]) -> Void) {
        searching?.cancel()
        searchResults = []
        searchQuery = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        let recent = recentSearchItems(searchQuery)
        guard !searchQuery.isEmpty else { return completionHandler(recent) }
        let center = map.centerCoordinate
        searching = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(150))
            guard let self, !Task.isCancelled else { return completionHandler([]) }
            let found = await self.planner.places(matching: searchText, near: Coordinates(lat: center.latitude, lng: center.longitude))
            guard !Task.isCancelled else { return completionHandler([]) }
            self.searchResults = Array(found.places.prefix(CPListTemplate.maximumItemCount))
            var seen = Set(recent.compactMap { ($0.userInfo as? CarPlace)?.id })
            var items = recent + self.searchResults.filter { seen.insert($0.id).inserted }.map { self.placeItem($0) }
            if items.isEmpty { items = [CPListItem(text: t("palette.commands.search.noResults"), detailText: nil)] }
            if found.offline { items.insert(CPListItem(text: t("guidance.car.offlineResults"), detailText: nil), at: 0) }
            completionHandler(Array(items.prefix(CPListTemplate.maximumItemCount)))
        }
    }

    func searchTemplate(_ searchTemplate: CPSearchTemplate, selectedResult item: CPListItem, completionHandler: @escaping () -> Void) {
        defer { completionHandler() }
        if let place = item.userInfo as? CarPlace {
            choose(place)
            return
        }
        if var entry = item.userInfo as? RecentSearchEntry {
            entry.row["at"] = .number(Date.now.timeIntervalSince1970 * 1000)
            RecentsStore.shared.record(search: entry)
            let query = entry.query
            searching?.cancel()
            searching = Task { [weak self, entry] in
                guard let self, let here = self.planner.here ?? self.mapCenter else { return }
                let places = await self.planner.repeatSearch(entry, near: here)
                guard !Task.isCancelled, self.interface.topTemplate === searchTemplate else { return }
                let items = places.prefix(CPListTemplate.maximumItemCount).map { self.placeItem($0) }
                let list = CPListTemplate(title: query, sections: [CPListSection(items: items)])
                list.emptyViewTitleVariants = [t("palette.commands.search.noResults")]
                self.interface.pushTemplate(list, animated: true) { _, _ in }
            }
            return
        }
        guard let id = item.userInfo as? String, let place = searchResults.first(where: { $0.id == id }) else { return }
        RecentsStore.shared.recordSearch(searchQuery)
        choose(place)
    }

    func searchTemplateSearchButtonPressed(_ searchTemplate: CPSearchTemplate) {
        RecentsStore.shared.recordSearch(searchQuery)
        if let first = searchResults.first { choose(first) }
    }

    private var mapCenter: Coordinates? {
        let center = map.centerCoordinate
        return Coordinates(lat: center.latitude, lng: center.longitude)
    }
}
