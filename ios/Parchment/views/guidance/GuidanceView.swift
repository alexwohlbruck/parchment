import ParchmentKit
import SwiftUI

/// `/navigate`, as `Guidance.vue`, presented like Maps' guidance. On phones the next turn sits in a card at the top,
/// the map follows underneath with the road-name pill and the map buttons, and the summary sheet is at the bottom; on
/// the wide layout the same pieces form the dash (`GuidanceDashLayout`). Leaving the view leaves guidance running; End
/// stops it.
struct GuidanceView: View {
    @Environment(WindowScope.self) private var scope
    @Environment(CommandStore.self) private var commands
    @Environment(DirectionsStore.self) private var directions
    let route: AppRoute

    @State private var camera = GuidanceCamera(mode: GuidanceSettingsStore.shared.guidance.cameraMode)
    @State private var bannerBottom: CGFloat = 0
    @State private var size: CGSize = .zero
    @State private var panels = GuidancePanels()
    @State private var stationLevelNames: [Double: String] = [:]
    @State private var safeArea = EdgeInsets()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.layoutMode) private var layout

    private let store = GuidanceStore.shared
    private let settings = GuidanceSettingsStore.shared
    @Environment(MapStore.self) private var map
    private let alternatives = AlternativeRoutesStore.shared
    private let parking = ParkingStore.shared
    private let docks = DockWatchStore.shared
    private let itinerary = BetterItineraryStore.shared
    private let recovery = MissedRecoveryStore.shared
    private let vehicles = VehicleSwitchStore.shared
    private let runs = RunChoicesStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        Group {
            if isDash { dash } else { phone }
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { size = $0 }
        .onGeometryChange(for: EdgeInsets.self) { $0.safeAreaInsets } action: { safeArea = $0 }
        .sheet(isPresented: .constant(store.isActive && router.route == .guidance && !isDash)) {
            GuidanceSheet(store: store, camera: camera, panels: panels, hasNextLeg: hasNextLeg, onContinue: continueTrip, onEnd: end)
        }
        .onChange(of: dashLeadingInset, initial: true) { _, inset in
            map.guidanceLeadingInset = inset
            if camera.state == .overview { showOverview() }
        }
        .onAppear(perform: appear)
        .onDisappear(perform: disappear)
        .onChange(of: pickableRide, initial: true) { _, index in runs.follow(index) }
        .onChange(of: docks.pickRequested) { _, requested in if requested { panels.open(.docks) } }
        .onChange(of: store.isActive) { _, active in
            guard !active else { return }
            alternatives.stop()
            docks.stop()
            itinerary.stop()
            recovery.stop()
            vehicles.stop()
            runs.follow(nil)
            leave()
        }
        .onChange(of: store.status) { _, status in if status == .arrived { flyToDestination() } }
        .task(id: parking.approach) {
            if parking.approach != nil { await parking.find() }
        }
        .task(id: camera.state) { await follow() }
        .task { await drawVehicle() }
        .task { await watchLanes() }
        .task(id: store.stationGuide.shown?.target.key) { await readStationLevels() }
        .onChange(of: store.stationGuide.shown != nil, initial: true) { _, step in map.engine?.showStationSigns(step) }
    }

    /// The banner, or the transit stage card in its place, with the chips and offers under it.
    private var bannerStack: some View {
        VStack(spacing: 8) {
            if let shown = store.stationGuide.shown, let text = store.stationGuide.text {
                StationStepCard(shown: shown, text: text, levelNames: stationLevelNames, onNext: store.nextStationStep, below: stageCard.map { AnyView(stageView($0, compact: true)) })
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bannerBottom = $0 }
            }
            if let stage = stageCard {
                if store.stationGuide.shown == nil {
                    stageView(stage, compact: false)
                        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bannerBottom = $0 }
                }
                if case .wait = stage, runs.picking { runPicker(toStopSec: 0) }
                if let view = recovery.view {
                    MissedRecoveryCard(view: view, onTake: recovery.take, onOtherRoutes: findAnotherWay)
                        .transition(.move(edge: .top).combined(with: .opacity))
                } else if let question = vehicles.question {
                    VehicleQuestionCard(question: question, onAnswer: vehicles.answer)
                        .transition(.move(edge: .top).combined(with: .opacity))
                }
            } else if store.stationGuide.shown != nil {
                EmptyView()
            } else if store.roam == nil || store.isWaitingForLocation || store.isLocationOff {
                ManeuverBanner(store: store, onPreviewRoute: previewRoute, dash: isRoomyDash)
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bannerBottom = $0 }
                if case .toStop(let boarding) = store.transit, let route = store.session?.route, let puck = store.puck {
                    let toStopSec = TransitProgress.secondsToStop(route, stage: .toStop(boarding), s: puck.s)
                    ApproachRace(boarding: boarding, toStopSec: toStopSec,
                                 runFactor: TransitProgress.walksToStop(route, segmentIndex: boarding.segmentIndex)
                                     ? NavigationPreferencesStore.shared.runPace : nil,
                                 lineName: store.transitInputs.indices.contains(boarding.segmentIndex)
                                     ? store.transitInputs[boarding.segmentIndex].lineName : nil,
                                 later: RunChoices.following(runs.choices(nowMs: Date.now.timeIntervalSince1970 * 1000, toStopSec: toStopSec),
                                                             bookedMs: boarding.departureMs),
                                 picking: runs.picking, onToggle: { runs.picking.toggle() })
                    if runs.picking { runPicker(toStopSec: toStopSec) }
                    if let view = recovery.view {
                        MissedRecoveryCard(view: view, onTake: recovery.take, onOtherRoutes: findAnotherWay)
                    }
                }
            } else {
                Color.clear.frame(height: 1)
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bannerBottom = $0 }
            }
            if store.isSignalLost {
                chip("guidance.signalLost", systemImage: "antenna.radiowaves.left.and.right.slash")
            } else if let ahead = store.hazardAhead {
                HazardChip(hazard: ahead.hazard, distance: ahead.distance)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
            if let offer = itinerary.offer {
                OfferCard(offer, onAccept: itinerary.accept, onDismiss: itinerary.dismiss)
                    .transition(.move(edge: .top).combined(with: .opacity))
            } else if let offer = alternatives.offer {
                OfferCard(offer, onAccept: alternatives.accept, onDismiss: alternatives.dismiss)
                    .transition(.move(edge: .top).combined(with: .opacity))
            } else if parking.isOffered, let destination = parking.destination, panels.path.isEmpty {
                ParkingOfferCard(destination: destination, onFind: { panels.open(.parking) }, onDismiss: parking.dismiss)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
            if let watched = docks.watched, store.status != .arrived, panels.path != [.docks] {
                DockWatchCard(docks: docks, need: watched.need)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .animation(.smooth, value: runs.picking)
        .animation(.smooth, value: store.stationGuide.shown?.target.key)
        .animation(.smooth, value: alternatives.offer)
        .animation(.smooth, value: itinerary.offer)
        .animation(.smooth, value: docks.watched)
        .animation(.smooth, value: parking.isOffered)
        .padding(.horizontal, 12)
        .animation(.smooth, value: store.isSignalLost)
        .animation(.smooth, value: store.hazardAhead?.hazard)
    }

    private var phone: some View {
        ZStack(alignment: .top) {
            Color.clear
            bannerStack.padding(.horizontal, 12)
                // A phone on its side keeps the banner to the leading column, the card's, and the map beside it.
                .frame(maxWidth: layout == .landscape ? FloatingSheetMetrics.compactWidth + 24 : nil)
                .frame(maxWidth: .infinity, alignment: layout == .landscape ? .leading : .center)
        }
        .overlay(alignment: .bottomLeading) {
            SpeedPanel(store: store)
                .padding(.leading, 16)
                .padding(.bottom, panels.peek + 16)
        }
        .overlay(alignment: .bottomTrailing) {
            if let mode = store.travelMode {
                GuidanceMapButtons(camera: camera, mode: mode)
                    .padding(.trailing, 16)
                    .padding(.bottom, panels.peek + 16)
            }
        }
        .overlay(alignment: .bottom) {
            roadStack.padding(.bottom, panels.peek + 24)
        }
    }

    /// The wide layout's dash: the banner and the sheet in a leading column, the map beside it.
    private var dash: some View {
        GuidanceDashLayout(panels: panels) {
            bannerStack
        } speed: { roomy in
            SpeedPanel(store: store, dash: roomy)
        } buttons: { roomy in
            if let mode = store.travelMode { GuidanceMapButtons(camera: camera, mode: mode, large: roomy) }
        } road: {
            roadStack
        } sheet: {
            GuidanceSheet(store: store, camera: camera, panels: panels, hasNextLeg: hasNextLeg, onContinue: continueTrip, onEnd: end)
        }
    }

    private var isDash: Bool { layout == .wide }

    /// The window, safe area included: roomy windows get the dash's larger, arm's-length sizes. A Mac is read up close.
    private var isRoomyDash: Bool {
        isDash && !AppPlatform.isMac && GuidanceDash.isRoomy(height: size.height + safeArea.top + safeArea.bottom)
    }

    /// The dash column's trailing edge from the window's leading edge, which guidance cameras frame beside.
    private var dashLeadingInset: CGFloat {
        isDash ? GuidanceDash.columnWidth(window: size.width + safeArea.leading + safeArea.trailing) : 0
    }

    private var roadStack: some View {
        VStack(spacing: 10) {
            if let handoff = store.handoff {
                HandoffCard(handoff: handoff) { }
                    .padding(.horizontal, 12)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            if let road = roadName, camera.state == .following, store.transit?.ride == nil {
                Text(verbatim: road)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 7)
                    .glassEffect(.regular, in: .capsule)
                    // On the phone the speed panel and map buttons share its baseline.
                    .padding(.horizontal, isDash ? 0 : Self.roadPillInset)
            }
        }
        .animation(.smooth, value: store.handoff)
    }

    /// The sheet's peek and the road-name pill above it, which the puck stays clear of.
    private var bottomObstruction: CGFloat { panels.peek + 60 }

    /// The speed panel's width and leading margin, plus a gap.
    private static let roadPillInset: CGFloat = 104

    /// Waiting, riding or past the plan take the banner's place; walking to the stop keeps the turns.
    /// The ride whose runs can still be swapped: walking to its stop or waiting there.
    private var pickableRide: Int? {
        switch store.transit {
        case .toStop(let boarding), .wait(let boarding): boarding.segmentIndex
        default: nil
        }
    }

    private func runPicker(toStopSec: Double) -> some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
            let nowMs = context.date.timeIntervalSince1970 * 1000
            RunPicker(choices: runs.choices(nowMs: nowMs, toStopSec: toStopSec), loading: runs.loading, nowMs: nowMs,
                      stopNames: stopNames, line: bookedLine, onChoose: { choice in Task { await runs.choose(choice) } })
        }
        .transition(.move(edge: .top).combined(with: .opacity))
    }

    private var bookedLine: (color: String?, textColor: String?) {
        guard let index = runs.segmentIndex, store.transitInputs.indices.contains(index) else { return (nil, nil) }
        return (store.transitInputs[index].lineColor, store.transitInputs[index].lineTextColor)
    }

    private var stopNames: [String: String] {
        guard let index = runs.segmentIndex, let route = store.session?.route, store.transitInputs.indices.contains(index) else { return [:] }
        return Dictionary(TransitProgress.rideStops(route, segmentIndex: index, segment: store.transitInputs[index]).map { ($0.key, $0.name) },
                          uniquingKeysWith: { first, _ in first })
    }

    private func stageView(_ stage: TransitStage, compact: Bool) -> TransitStageCard {
        TransitStageCard(stage: stage, segment: store.transitInputs.indices.contains(stage.segmentIndex) ? store.transitInputs[stage.segmentIndex] : nil,
                         after: afterRide(stage), certainty: RideEstimator.certainty(store.rideEstimate),
                         onAnotherWay: findAnotherWay, onGotOff: { store.alight(stage.segmentIndex) },
                         onNextRun: recovery.view == nil ? { Task { await recovery.catchNextRun() } } : nil,
                         noLaterRun: recovery.noLaterRun, approach: vehicles.approach,
                         compact: compact, picking: runs.picking, onPickRun: { runs.picking.toggle() })
    }

    private var stageCard: TransitStage? {
        guard let stage = store.transit, store.status == .navigating, !store.isOffRoute, !store.isWaitingForLocation else { return nil }
        if case .toStop = stage { return nil }
        return stage
    }

    private func afterRide(_ stage: TransitStage) -> AfterRide? {
        guard case .riding = stage, let segments = store.session?.segments else { return nil }
        return AfterRide.of(segments.map(AfterRideSegment.init), index: stage.segmentIndex)
    }

    /// Plans from here to the end with every mode, in place of the guided leg (`findAnotherWay`).
    private func findAnotherWay() {
        guard let session = store.session, let end = session.route.points.last else { return }
        let destination = session.destinationPlace
        store.stop()
        if let here = directions.currentLocationStop() { directions.setStop(0, here) }
        directions.setStop(directions.waypoints.count - 1, Waypoint(point: end, place: destination))
        directions.setModeSelection([SelectedMode.multi])
        router.replace(with: .directions())
    }

    private var roadName: String? {
        guard let route = store.followed, let s = store.puck?.s else { return nil }
        return GuidanceText.road(GuidanceDisplay.roadLabel(route, s))
    }

    private func chip(_ key: LocalizedStringKey, systemImage: String) -> some View {
        Label(key, systemImage: systemImage)
            .font(.footnote.weight(.semibold))
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .glassEffect(.regular.tint(.orange.opacity(0.3)), in: .capsule)
            .transition(.opacity)
    }

    // MARK: Camera

    /// Draws the following camera at the pace the frame asks for, or frames the whole route.
    private func follow() async {
        if camera.state == .overview { return showOverview() }
        while !Task.isCancelled {
            var wait = 0.25
            if let route = store.followed, let puck = store.puck, scenePhase == .active {
                let dash = map.guidanceLeadingInset > 0
                let bottom = dash ? safeArea.bottom : bottomObstruction
                let visible = dash ? VisibleMap(top: Double(safeArea.top), height: Double(max(size.height, 1)))
                    : VisibleMap(top: Double(bannerBottom), height: Double(max(size.height - bannerBottom - bottomObstruction, 1)))
                let now = Date().timeIntervalSince1970
                if let frame = camera.frame(route: route, puck: puck, bearingMode: settings.guidance.bearingMode, visible: visible,
                                            current: map.engine?.cameraState, lift: map.engine?.deckLift(at: puck.s) ?? 0,
                                            facing: store.facing(at: now), t: now) {
                    map.engine?.setGuidanceCamera(frame, bottomInset: bottom, duration: 0)
                    wait = max(frame.nextFrameSec, 1.0 / 60)
                }
            }
            try? await Task.sleep(for: .seconds(wait))
        }
    }

    /// Poses the 3D vehicle, or else the arrow marker turned to the facing, each frame.
    private func drawVehicle() async {
        defer {
            map.engine?.setVehiclePuck(nil)
            map.engine?.setNavigationMarker(nil)
        }
        while !Task.isCancelled {
            let budget = camera.budget
            let choice = store.vehicle(allow3d: budget.allow3d)
            guard scenePhase == .active, let puck = store.framePuck() else {
                try? await Task.sleep(for: .seconds(0.25))
                continue
            }
            if let model = choice.indicator.model {
                map.engine?.setNavigationMarker(nil)
                map.engine?.setVehiclePuck(VehiclePose(model: model, color: choice.color, position: puck.position, bearing: puck.bearing,
                                                       lift: map.engine?.deckLift(at: puck.s) ?? 0, routeMeasure: puck.snapped ? puck.s : nil))
            } else {
                map.engine?.setVehiclePuck(nil)
                map.engine?.setNavigationMarker(NavigationMarkerPose(
                    position: puck.position, heading: store.facing(at: Date().timeIntervalSince1970)?.bearing,
                    color: choice.color, estimated: puck.estimated, lift: map.engine?.deckLift(at: puck.s) ?? 0, routeMeasure: puck.snapped ? puck.s : nil
                ))
            }
            try? await Task.sleep(for: .seconds(max(budget.minFrameSec, 1.0 / 60)))
        }
    }

    private func watchLanes() async {
        while !Task.isCancelled {
            if scenePhase == .active { store.lookForLanes { map.engine?.roadGlyphs(near: $0) ?? [] } }
            try? await Task.sleep(for: .seconds(0.5))
        }
    }

    /// The station's level names, once its indoor tiles are in.
    private func readStationLevels() async {
        stationLevelNames = [:]
        guard let point = store.stationGuide.shown?.target.walk.geometry.first, point.count >= 2 else { return }
        for _ in 0..<10 where !Task.isCancelled {
            stationLevelNames = map.engine?.venueLevelNames(at: Coordinates(lat: point[1], lng: point[0])) ?? [:]
            if !stationLevelNames.isEmpty { return }
            try? await Task.sleep(for: .seconds(2))
        }
    }

    /// What covers the map's top and bottom: the phone's banner and sheet, or in the dash only the safe area.
    private var frameTop: CGFloat { map.guidanceLeadingInset > 0 ? safeArea.top : bannerBottom }
    private var frameBottom: CGFloat { map.guidanceLeadingInset > 0 ? safeArea.bottom : panels.peek }

    private func showOverview() {
        guard let route = store.followed, let bounds = PreviewCamera.overview(route) else { return }
        map.engine?.fitGuidance(bounds, top: frameTop, bottom: frameBottom, pitch: 0, bearing: 0, duration: 0.9)
    }

    private func flyToDestination() {
        camera.release()
        guard let end = store.session?.route.points.last else { return }
        map.engine?.setGuidanceCamera(CameraFrame(center: end, zoom: 17, pitch: map.engine?.cameraState?.pitch ?? 0,
                                                  bearing: map.engine?.cameraState?.bearing ?? 0, topInset: frameTop, nextFrameSec: 1),
                                      bottomInset: frameBottom, duration: 1.2)
    }

    // MARK: Lifecycle

    private func appear() {
        guard store.isActive else { return router.replace(with: .directions()) }
        WindowRegistry.shared.claimGuidance(for: scope)
        UIApplication.shared.isIdleTimerDisabled = true
        map.engine?.showGuidancePuck(true)
        alternatives.start()
        docks.start()
        itinerary.start()
        recovery.start()
        vehicles.start()
        map.onUserCameraGesture = { [camera] in camera.userMoved(at: Date().timeIntervalSince1970) }
        commands.immersiveEscape = { [panels] in panels.close() }
        camera.resume()
        #if DEBUG
        if (LaunchOptions.expand ?? "").contains("north") { camera.mode = .northUp }
        if (LaunchOptions.expand ?? "").contains("itinerary") {
            Task {
                try? await Task.sleep(for: .seconds(6))
                await itinerary.check()
            }
        }
        if (LaunchOptions.expand ?? "").contains("alternative") {
            Task {
                try? await Task.sleep(for: .seconds(6))
                await alternatives.check(force: true)
            }
        }
        for part in (LaunchOptions.expand ?? "").split(separator: ",") where part.hasPrefix("vehicle:") {
            let fields = part.dropFirst(8).split(separator: "/")
            guard let indicator = fields.first.flatMap({ VehicleIndicator(rawValue: String($0)) }) else { continue }
            let mode = VehicleIndicators.puckMode(store.travelMode ?? "driving")
            GuidanceSettingsStore.shared.guidance.vehicle = VehicleIndicators.withVehicle(
                GuidanceSettingsStore.shared.guidance.vehicle, mode: mode, indicator: indicator, color: fields.dropFirst().first.map { "#\($0)" })
        }
        if (LaunchOptions.expand ?? "").contains("runs") {
            Task {
                try? await Task.sleep(for: .seconds(14))
                runs.picking = true
            }
        }
        if (LaunchOptions.expand ?? "").contains("take-early") {
            Task {
                try? await Task.sleep(for: .seconds(40))
                if let early = runs.choices(nowMs: Date.now.timeIntervalSince1970 * 1000, toStopSec: 0).first(where: { $0.exit != nil }) {
                    await runs.choose(early)
                }
            }
        }
        for part in (LaunchOptions.expand ?? "").split(separator: ",") where part.hasPrefix("station-next:") {
            Task {
                while store.stationGuide.shown == nil { try? await Task.sleep(for: .seconds(1)) }
                for _ in 0..<(Int(part.dropFirst(13)) ?? 0) {
                    try? await Task.sleep(for: .seconds(2))
                    store.nextStationStep()
                }
            }
        }
        if (LaunchOptions.expand ?? "").contains("away") {
            Task {
                try? await Task.sleep(for: .seconds(8))
                router.back()
            }
        }
        #endif
    }

    private func disappear() {
        UIApplication.shared.isIdleTimerDisabled = false
        map.onUserCameraGesture = nil
        map.guidanceLeadingInset = 0
        commands.immersiveEscape = nil
        map.engine?.showStationSigns(false)
        map.engine?.showGuidancePuck(false)
    }

    private func previewRoute() {
        guard let session = store.session else { return }
        RoutePreviewStore.shared.open(trip: session.trip, legIndex: session.legIndex)
        store.stop()
        router.push(.routePreview)
    }

    private var hasNextLeg: Bool { store.nextLeg != nil || directions.onwardLeg != nil }

    /// On to the next leg of this trip, or else to choosing how to reach the next stop, leaving now.
    private func continueTrip() {
        if store.nextLeg != nil { return store.continueToNextLeg() }
        guard let onward = directions.onwardLeg else { return }
        store.stop()
        directions.leaveNow(onward.leg)
        router.replace(with: .directions())
    }

    private func end() {
        let arrivedAtEnd = store.status == .arrived && store.nextLeg == nil
        let destination = store.session?.destinationPlace
        store.stop()
        if arrivedAtEnd, let destination {
            router.replace(with: PlaceRoute.route(for: destination.id))
        } else {
            router.back()
        }
    }

    /// Guidance ended on its own (the auto-end after arriving): show what End would have.
    private func leave() {
        guard router.route == .guidance else { return }
        if let place = store.endedAtPlace {
            router.replace(with: PlaceRoute.route(for: place.id))
        } else {
            router.back()
        }
    }
}
