import ParchmentKit
import SwiftUI

/// `TripDetail.vue` as planned (14b), presented as Maps' route details: the hero pinned under the sheet's bar with Share
/// and Save beside Close, then the strip and the timeline. Finds the trip in the list, a saved copy (`st`), a snapshot
/// (`pt`) or a re-plan matching `sig`. Transit trips run live (14c): advice, a board per ride and moving onto another run.
/// Start and Preview are 14e's.
struct TripDetailView: View {
    let route: AppRoute

    @State private var stored: TripOption?
    @State private var recovering = false
    @State private var checked = false
    @State private var colorBy: RouteProfile?
    @State private var openLegs: Set<Int> = []
    @State private var highlighted: InstructionKey?
    @State private var link: (key: String, url: URL)?
    @State private var linkFailed: String?
    @State private var saving = false
    @State private var heroHeight: CGFloat = 0
    @State private var navigationInset: CGFloat = 0
    @State private var transit = TripTransitModel()
    @Environment(\.scenePhase) private var scenePhase

    private let store = DirectionsStore.shared
    private let savedTrips = SavedTripsStore.shared
    private let auth = AuthStore.shared
    private let sheets = SheetStore.shared
    private let map = MapStore.shared

    private var id: String {
        if case .trip(let id, _) = route { id } else { "" }
    }

    private var query: DirectionsQuery { route.directionsQuery ?? DirectionsQuery() }

    /// The list's own trip, else the stored copy, else the re-plan's trip with the same signature.
    private var trip: TripOption? {
        let list = store.trips?.trips
        if let byId = list?.first(where: { $0.id == id }) { return byId }
        if store.legs.isActive, let journey = store.journey, journey.id == id { return journey }
        if let stored { return stored }
        guard let sig = query.sig else { return nil }
        return list?.first { $0.signature == sig }
    }

    private var canSave: Bool { auth.hasPermission(.only(.libraryWrite)) }

    var body: some View {
        let trip = trip
        let details = trip?.segments.map(LegDetail.init) ?? []
        ScrollView {
            if let trip {
                LazyVStack(alignment: .leading, spacing: 0, pinnedViews: [.sectionHeaders]) {
                    Section {
                        content(trip, details: details)
                    } header: {
                        hero(trip)
                    }
                }
            } else if recovering || store.loading || !checked {
                skeleton
            } else {
                gone
            }
        }
        .scrollEdgeEffectStyle(.hard, for: .top)
        .presentationBackground(Color(.systemBackground))
        .navigationTitle(trip.map { _ in SavedTrips.title(request) } ?? "")
        .toolbarTitleDisplayMode(.inline)
        .toolbar {
            if let trip { actions(trip) }
            SheetCloseRoom()
        }
        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: {
            navigationInset = $0
            updatePeek()
        }
        .task(id: "\(query.pt ?? "")|\(query.st ?? "")") { await recover() }
        .task(id: canSave) { if canSave { await savedTrips.refresh() } }
        .task(id: trip.map { savedKey($0) }) { if let trip { await prepareLink(trip) } }
        .onChange(of: trip?.id, initial: true) { _, _ in showTrip() }
        .task(id: liveKey(trip)) { await runLive() }
        .onChange(of: drawing(trip, details: details), initial: true) { _, drawing in store.tripPageDrawing = drawing }
        .onChange(of: redirects) { _, redirect in if redirect { Router.shared.replace(with: .directions(query)) } }
        .onDisappear(perform: leave)
        #if DEBUG
        .onAppear {
            colorBy = LaunchOptions.colorBy.flatMap(RouteProfile.init(rawValue:))
            for part in (LaunchOptions.expand ?? "").split(separator: ",") where part.hasPrefix("leg:") {
                if let leg = Int(part.dropFirst(4)) { openLegs.insert(leg) }
            }
        }
        .task(id: trip?.id) {
            let parts = (LaunchOptions.expand ?? "").split(separator: ",")
            guard let trip, parts.contains("start") || parts.contains("preview"), !LaunchOptions.consumed("start") else { return }
            try? await Task.sleep(for: .seconds(1))
            if parts.contains("preview") { preview(trip, leg: 0) } else { start(trip, leg: 0) }
        }
        #endif
    }

    // MARK: Finding the trip

    private func recover() async {
        if !query.url.wp.isEmpty, store.filledStops.isEmpty { store.apply(query.url) }
        defer { checked = true }
        guard store.trips?.trips.contains(where: { $0.id == id }) != true, query.pt != nil || query.st != nil else { return }
        recovering = true
        defer { recovering = false }
        if let st = query.st {
            await savedTrips.refresh()
            stored = savedTrips.trip(st)?.body.flatMap { TripResponse.stored($0.trip) }
        }
        if stored == nil, let pt = query.pt, let opened = await store.openSnapshot(pt) {
            stored = opened
            store.rememberSnapshot(opened, query: query.url, pt: pt)
        }
    }

    private func showTrip() {
        guard let trip else { return }
        if trip == stored { store.showOpenedTrip(trip) } else { store.selectTrip(trip.id) }
        frame(trip)
        if colorBy.map({ !TripStrip.profiles(stripSegments(trip)).contains($0) }) == true { colorBy = nil }
    }

    /// The list moved on: back to Directions, once recovery and planning have settled.
    private var redirects: Bool {
        checked && trip == nil && !recovering && !store.loading && store.trips != nil
    }

    private func leave() {
        store.tripPageDrawing = nil
        store.showOpenedTrip(nil)
        let stack = Router.shared.contentStack
        guard !stack.contains(route), !stack.contains(where: { if case .directions = $0 { true } else { false } }) else { return }
        store.clearTrip()
    }

    // MARK: Onward leg (14d)

    /// The leg after the active one while it waits for the rider to say when they leave, and where it goes.
    private var onwardLeg: (leg: Int, place: String)? {
        let legs = store.legs
        let next = legs.activeLeg + 1
        guard legs.isActive, next < legs.plans.count, legs.plans[next].status == .waiting else { return nil }
        let stops = store.filledStops
        guard next + 1 < stops.count else { return nil }
        return (next, Waypoints.label(stops[next + 1]))
    }

    private func onwardCard(_ onward: (leg: Int, place: String)) -> some View {
        HStack(spacing: 12) {
            Image(systemName: "arrow.turn.down.right")
                .font(.body.weight(.semibold))
                .foregroundStyle(.secondary)
                .frame(width: 28)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: t("directions.legs.next", ["place": onward.place])).font(.subheadline.weight(.semibold)).lineLimit(1)
                Text("directions.legs.whenReady").font(.footnote).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            Button("directions.legs.planNext") {
                store.legs.activeLeg = onward.leg
                Router.shared.back()
            }
            .buttonStyle(.bordered)
            .controlSize(.small)
        }
        .padding(12)
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 12, style: .continuous))
    }

    // MARK: Live transit

    private var prefs: TripTransitModel.Prefs { store.transitPrefs }

    /// Restarts the board loop for a new trip, when it moves onto another run, and on returning to the app.
    private func liveKey(_ trip: TripOption?) -> String? {
        guard let trip, trip.segments.contains(where: { $0.mode == "transit" }), scenePhase == .active else { return nil }
        return "\(trip.id)|\(trip.startTime.timeIntervalSince1970)"
    }

    /// Boards every 30 s while the page shows and the app is in front; the web refreshes a hidden tab too.
    private func runLive() async {
        guard let trip else { return }
        transit.reset(for: trip)
        transit.onChange = { moved in
            store.replaceTrip(moved)
            if stored?.id == moved.id { stored = moved }
        }
        while !Task.isCancelled {
            guard let current = self.trip else { return }
            await transit.load(current, prefs: prefs, now: .now)
            try? await Task.sleep(for: .seconds(30))
        }
    }

    // MARK: Map

    /// Fits the trip and its stops above the sheet, unless the map already shows them well (14's framing).
    private func frame(_ trip: TripOption) {
        guard let bounds = TripBounds.bounds(lines: trip.segments.map(\.geometry), stops: store.filledStops.compactMap(\.point)) else { return }
        let cover = min(map.contentSheetCover, map.screenHeight / 2)
        guard !TripBounds.fillsView(bounds, view: map.engine?.visibleBounds(sheetCover: cover)) else { return }
        map.engine?.frame(.fit(bounds, maxZoom: 19, duration: 1), sheetCover: cover)
    }

    private func stripSegments(_ trip: TripOption) -> [StripSegment] {
        trip.segments.map { $0.stripSegment(LegDetail($0)) }
    }

    /// Colour by wins on the legs it covers; an open cycling leg shows its comfort on its own.
    private func drawing(_ trip: TripOption?, details: [LegDetail]) -> TripPageDrawing? {
        guard let trip else { return nil }
        let strip = zip(trip.segments, details).map { $0.stripSegment($1) }
        var profiles: [Int: RouteProfile] = [:]
        for (i, segment) in strip.enumerated() {
            if let colorBy, TripStrip.canColorBy(segment, colorBy) {
                profiles[i] = colorBy
            } else if openLegs.contains(i), segment.mode == "cycling" || segment.mode == "biking", !segment.edgeSegments.isEmpty {
                profiles[i] = .stress
            }
        }
        let legs = zip(trip.segments, details).map { $0.timelineLeg($1) }
        return TripPageDrawing(tripId: trip.id, profiles: profiles, instructionPoints: TripPageDrawing.instructionPoints(trip, details: details),
                               highlighted: highlighted,
                               placeStops: TripTimeline.placeStops(legs, fallbackLabel: t("directions.waypointName.stop")))
    }

    // MARK: Share and save

    /// The trip's planning inputs, signed with the itinerary shown.
    private var request: [String: JSONValue] {
        TripSnapshot.request(query.url, signature: trip?.signature ?? query.sig ?? "").objectValue ?? [:]
    }

    private func savedKey(_ trip: TripOption) -> String {
        SavedTrips.key(request: request, segments: trip.signatureSegments, startTime: ISODate.format(trip.startTime))
    }

    private var savedTrip: SavedTrip? {
        guard let trip else { return nil }
        let key = savedKey(trip)
        return savedTrips.trips.first { $0.body.flatMap(SavedTrips.key) == key }
    }

    private var title: String { savedTrip?.name?.nilIfEmpty ?? SavedTrips.title(request) }

    /// The link is ready before the tap, so the share sheet opens at once.
    private func prepareLink(_ trip: TripOption) async {
        let key = savedKey(trip)
        guard link?.key != key else { return }
        guard let pt = await store.snapshot(trip, query: query.url) else {
            linkFailed = key
            return
        }
        linkFailed = nil
        var shared = query
        shared.sig = trip.signature
        shared.pt = pt
        let origin = ServerPreset.webOrigin(for: ServerStore.shared.selected).absoluteString
        let base = origin.hasSuffix("/") ? String(origin.dropLast()) : origin
        guard let url = URL(string: base + RouteParser.path(for: .trip(id: trip.id, query: shared))) else { return }
        link = (key, url)
        if query.pt != pt { Router.shared.setQuery(shared, for: route) }
    }

    @ToolbarContentBuilder
    private func actions(_ trip: TripOption) -> some ToolbarContent {
        ToolbarItemGroup(placement: .topBarTrailing) {
            if let link, link.key == savedKey(trip) {
                ShareLink(item: link.url, subject: Text(verbatim: title), message: Text(verbatim: title)) {
                    Label("general.share", systemImage: "square.and.arrow.up")
                }
            } else if linkFailed == savedKey(trip) {
                Button {
                    Task {
                        await prepareLink(trip)
                        if linkFailed == savedKey(trip) { BannerStore.shared.error(t("directions.tripPage.shareFailed")) }
                    }
                } label: {
                    Label("general.share", systemImage: "square.and.arrow.up")
                }
            } else {
                ProgressView()
            }
            if canSave {
                Button(action: toggleSaved) {
                    Label(savedTrip == nil ? "general.save" : "general.unsave", systemImage: savedTrip == nil ? "bookmark" : "bookmark.fill")
                }
                .disabled(saving)
                .accessibilityAddTraits(savedTrip == nil ? [] : .isSelected)
            }
        }
    }

    private func toggleSaved() {
        guard let trip, !saving, let tripJSON = trip.json.objectValue else { return }
        saving = true
        let existing = savedTrip
        let body = SavedTripBody(request: request, trip: tripJSON, tripId: trip.id, startTime: ISODate.format(trip.startTime),
                                 endTime: ISODate.format(trip.endTime))
        let name = title
        Task {
            defer { saving = false }
            do {
                if let existing { try await savedTrips.delete(existing) } else { try await savedTrips.save(name: name, body: body) }
            } catch {
                BannerStore.shared.error(t(existing == nil ? "library.trips.saveFailed" : "library.trips.deleteFailed"))
            }
        }
    }

    // MARK: Layout

    private func hero(_ trip: TripOption) -> some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: TripListAdvice.tick)) { context in
            heroContent(trip, now: context.date)
                .task(id: context.date) {
                    await transit.tick(trip, prefs: prefs, now: context.date, start: store.trips?.waypoints.first?.coordinate)
                }
        }
        .background(Color(.systemBackground))
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: {
            heroHeight = $0
            updatePeek()
        }
    }

    private func heroContent(_ trip: TripOption, now: Date) -> some View {
        let nowMs = now.timeIntervalSince1970 * 1000
        let advice = transit.advice(trip, prefs: prefs, now: nowMs)
        let status = advice.flatMap { TripAdviceStatus.status($0, now: nowMs, surface: .header) }
        let tracking = transit.tracking(trip, advice: advice)
        return VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                DurationText(seconds: trip.totalDuration, valueFont: .system(size: 36, weight: .bold), unitFont: .system(size: 22, weight: .semibold))
                    .foregroundStyle(.primary)
                Text(verbatim: DistanceFormat.format(meters: trip.totalDistance, units: AppStore.shared.unitSystem))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            timesLine(trip, tracking: tracking)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .monospacedDigit()
                .contentTransition(.numericText())
            if let status { AdviceStatusLine(status: status).font(.subheadline).padding(.top, 6) }
            startButton(trip, now: now).padding(.top, 10)
            if let blocker = GuidanceStarter.shared.activeBlocker { LocationBlockedNotice(blocker: blocker).padding(.top, 4) }
            if let note = transit.switchedNote {
                Label(note, systemImage: "arrow.triangle.2.circlepath")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 10, style: .continuous))
                    .padding(.top, 8)
                    .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 16)
        .padding(.bottom, 10)
        .animation(.smooth, value: transit.switchedNote)
    }

    // MARK: Start (14e)

    /// Start, Go to or Preview, by where the traveller is (`useStartEligibility`, re-checked with the hero's tick).
    @ViewBuilder
    private func startButton(_ trip: TripOption, now: Date) -> some View {
        if let leg = LegNavigation.isNavigable(trip, legIndex: 0) ? 0 : LegNavigation.nextNavigableLeg(trip, after: 0) {
            let segments = LegNavigation.segments(trip, legIndex: leg)
            let fix = LocationService.shared.location.map {
                PositionFix(position: Coordinates(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude),
                            accuracy: $0.horizontalAccuracy, atMs: $0.timestamp.timeIntervalSince1970 * 1000)
            }
            let eligibility = StartCorridor.eligibility(segments.map(RouteSegment.init), fix: fix, nowMs: now.timeIntervalSince1970 * 1000)
            if eligibility == .preview {
                Button { preview(trip, leg: leg) } label: {
                    Label("guidance.preview.action", systemImage: "map").font(.headline).frame(maxWidth: .infinity, minHeight: 34)
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .controlSize(.large)
            } else {
                Button { start(trip, leg: leg) } label: {
                    Label { Text(verbatim: startLabel(segments)) } icon: { Image(systemName: "location.north.fill") }
                        .font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 34)
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .controlSize(.large)
                .tint(.green)
            }
        }
    }

    private func startLabel(_ segments: [TimelineSegment]) -> String {
        guard let name = segments.last.flatMap({ ($0.end ?? $0.raw["end"])?["label"]?.stringValue })?.nilIfEmpty else {
            return t("guidance.start")
        }
        return t("directions.goTo", ["place": name])
    }

    private func start(_ trip: TripOption, leg: Int) {
        Task {
            if await GuidanceStarter.shared.start(trip: trip, legIndex: leg) { Router.shared.push(.guidance) }
        }
    }

    private func preview(_ trip: TripOption, leg: Int) {
        RoutePreviewStore.shared.open(trip: trip, legIndex: leg)
        Router.shared.push(.routePreview)
    }

    /// Leave – arrive, then where the boarded run's times come from, then the fare.
    private func timesLine(_ trip: TripOption, tracking: TripTransitModel.Tracking?) -> Text {
        var text = Text(verbatim: TripDisplay.timeRange(trip.startTime, trip.endTime))
        switch tracking {
        case .scheduled: text = text + Text(verbatim: " · " + t("directions.advice.status.scheduled"))
        case .mayNotRun:
            text = text + Text(verbatim: " · ") + Text(verbatim: t("directions.advice.status.mayNotRun"))
                .foregroundStyle(TripAdviceStatus.Tone.doubt.color ?? .orange)
        default: break
        }
        if let cost = trip.cost { text = text + Text(verbatim: " · " + TripDisplay.currency(cost.amount, code: cost.currency)) }
        return text
    }

    private func content(_ trip: TripOption, details: [LegDetail]) -> some View {
        let strip = zip(trip.segments, details).map { $0.stripSegment($1) }
        let stops = TimelineStop.stops(store.trips?.waypoints ?? [], start: trip.startTime, end: trip.endTime)
        let last = trip.segments.last
        let entries = TripTimeline.entries(
            zip(trip.segments, details).map { $0.timelineLeg($1) },
            waypoints: stops,
            origin: { TimelineStop(id: "origin", role: .origin, title: t("directions.leg.start"), time: trip.segments.first?.startTime ?? trip.startTime) },
            destination: {
                TimelineStop(id: "destination", role: .destination, title: details.last?.end?.label ?? t("directions.leg.destination"),
                         time: last?.endTime ?? trip.endTime)
            },
            stopLabel: t("directions.waypointName.stop")
        )
        return VStack(alignment: .leading, spacing: 20) {
            if stored == nil, store.plannedOffline { OfflineDataNotice(text: "offlineMaps.notice.directions") }
            TripStripView(trip: trip, strip: strip, stops: stops, colorBy: $colorBy)
            TripTimelineView(trip: trip, details: details, entries: entries, context: TripTimelineContext(
                openLegs: openLegs,
                onToggleLeg: { i in if openLegs.contains(i) { openLegs.remove(i) } else { openLegs.insert(i) } },
                highlighted: highlighted,
                onHighlight: { highlighted = $0 },
                premium: auth.hasPermission(.only(.premiumNavigation)),
                live: liveContext(trip)
            ))
            if let onward = onwardLeg { onwardCard(onward) }
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, 24)
    }

    private func liveContext(_ trip: TripOption) -> TripLiveContext {
        let now = Date.now
        let nowMs = now.timeIntervalSince1970 * 1000
        let reach = transit.advice(trip, prefs: prefs, now: nowMs).map { TripAdviceStatus.reach($0.state) }
        return TripLiveContext(
            now: now,
            cards: { transit.cards(trip, $0, prefs: prefs, now: nowMs, adviceReach: reach) },
            alerts: { transit.legAlerts($0, now: now) },
            busy: transit.rebooking,
            onChoose: { index, ms in Task { await transit.pick(trip, index, ms) } }
        )
    }

    private var skeleton: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text.skeleton(words: 2).scaledFont(36, weight: .bold, relativeTo: .largeTitle)
            Text.skeleton(words: 3).font(.subheadline)
            Text.skeleton(words: 6).font(.subheadline)
            VStack(alignment: .leading, spacing: 20) {
                ForEach(0..<3, id: \.self) { _ in
                    HStack(spacing: 12) {
                        Circle().frame(width: 28, height: 28)
                        VStack(alignment: .leading, spacing: 6) {
                            Text.skeleton(words: 3).font(.subheadline)
                            Text.skeleton(words: 5).font(.footnote)
                        }
                    }
                }
            }
            .padding(.top, 24)
        }
        .padding(.horizontal, 16)
        .redacted(reason: .placeholder)
        .shimmering()
        .accessibilityHidden(true)
    }

    private var gone: some View {
        ContentUnavailableView {
            Label("directions.tripPage.gone", systemImage: "clock.badge.xmark")
        } description: {
            Text("directions.tripPage.goneBody")
        } actions: {
            Button {
                Router.shared.replace(with: .directions(query))
            } label: {
                Label("directions.tripPage.planAgain", systemImage: "arrow.clockwise")
            }
            .buttonStyle(.bordered)
        }
        .padding(.top, 24)
    }

    /// The peek is the hero under the sheet's bar.
    private func updatePeek() {
        let half = map.screenHeight / 2
        guard half > 0, navigationInset > 0, heroHeight > 0 else { return }
        let bottom = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.bottom ?? 0
        let peek = min((navigationInset + heroHeight + 8 - bottom).rounded(), half - 24)
        if sheets.measuredPeek[route] != peek { sheets.measuredPeek[route] = peek }
    }
}
