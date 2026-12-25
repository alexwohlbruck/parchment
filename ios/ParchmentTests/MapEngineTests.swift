import Foundation
import ParchmentKit
import Testing
@testable import Parchment

struct MapEngineChoiceTests {
    @Test(arguments: [
        (true, true, false, MapEngineId.ressel),
        (false, true, false, .maplibre),
        (true, false, false, .maplibre),
        (true, true, true, .maplibre),
    ])
    func runsResselOnlyWhenAllowedBuiltAndWorking(permitted: Bool, built: Bool, failed: Bool, engine: MapEngineId) {
        #expect(MapEngineId.resolve(.ressel, permitted: permitted, built: built, failed: failed) == engine)
        #expect(MapEngineId.resolve(.maplibre, permitted: permitted, built: built, failed: failed) == .maplibre)
    }
}

struct MapEngineHandoverTests {
    @Test func theOldMapStaysUntilTheNewOneHasDrawn() {
        var handover = MapEngineHandover()
        handover.want(.maplibre)
        #expect(handover.shown == .maplibre && handover.coming == nil)
        handover.want(.ressel)
        #expect(handover.shown == .maplibre && handover.isMounted(.ressel))
        handover.arrived(.maplibre)
        #expect(handover.shown == .maplibre)
        handover.arrived(.ressel)
        #expect(handover.shown == .ressel && !handover.isMounted(.maplibre))
    }

    @Test func aMapThatFailsWhileComingLeavesTheOldOneAlone() {
        var handover = MapEngineHandover()
        handover.want(.maplibre)
        handover.want(.ressel)
        handover.want(.maplibre)
        #expect(handover.shown == .maplibre && handover.coming == nil)
    }
}

@MainActor
struct MapEngineCameraTests {
    @Test func theNextMapOpensWhereTheLastOneLooked() {
        let store = MapStore(defaults: UserDefaults(suiteName: "MapEngineCameraTests-\(UUID().uuidString)")!)
        store.handOverCamera()
        #expect(store.initialCamera == .default)
        let engine = StillEngine()
        store.engine = engine
        store.handOverCamera()
        #expect(store.initialCamera == MapCamera(latitude: 38.9, longitude: -77, zoom: 15, bearing: 20, pitch: 55))
    }
}

/// An engine that only stands somewhere.
@MainActor
private final class StillEngine: MapEngine {
    var center: Coordinates? { Coordinates(lat: 38.9, lng: -77) }
    var cameraState: (zoom: Double, pitch: Double, bearing: Double)? { (15, 55, 20) }
    var attributions: [MapAttribution] { [] }
    var userLocation: Coordinates? { nil }
    func resetNorth() {}
    func orient(bearing: Double, pitch: Double) {}
    func tilt(to pitch: Double) {}
    func snapRotation() {}
    func locate() {}
    func zoom(by levels: Double) {}
    func pan(by offset: CGVector) {}
    func setBottomPadding(_ padding: CGFloat) {}
    func setLeadingPadding(_ padding: CGFloat) {}
    func updateAttribution() {}
    func showSelectedPlace(_ place: SelectedPlace?) {}
    func frame(_ framing: PlaceCamera.Framing, sheetCover: CGFloat) {}
    func screenPoint(of coordinates: Coordinates) -> CGPoint? { nil }
    func coordinates(at point: CGPoint) -> Coordinates? { nil }
    func fit(_ bounds: PlaceGeometry.Bounds, into rect: CGRect) {}
    func visibleBounds(sheetCover: CGFloat?) -> MapBounds? { nil }
    func setGuidanceCamera(_ frame: CameraFrame, bottomInset: CGFloat, duration: TimeInterval) {}
    func fitGuidance(_ bounds: MapBounds, top: CGFloat, bottom: CGFloat, pitch: Double, bearing: Double, duration: TimeInterval) {}
    func showGuidancePuck(_ shown: Bool) {}
    func showStationSigns(_ shown: Bool) {}
    func roadGlyphs(near: Coordinates) -> [RoadGlyph] { [] }
    func venueLevelNames(at: Coordinates) -> [Double: String] { [:] }
    func setNavigationMarker(_ pose: NavigationMarkerPose?) {}
    func setVehiclePuck(_ pose: VehiclePose?) {}
    func deckLift(at s: Double) -> Double { 0 }
}

@MainActor
struct MapEngineStoreTests {
    private let settings = MapSettingsStore(defaults: UserDefaults(suiteName: "MapEngineStoreTests-\(UUID().uuidString)")!)

    private func store(permitted: Bool = true, built: Bool = true, report: @escaping () -> Void = {}) -> MapEngineStore {
        MapEngineStore(settings: settings, built: built, permitted: { permitted }, report: report)
    }

    @Test func offersAChoiceOnlyWithThePermissionAndTheEngine() {
        #expect(store().isOffered)
        #expect(!store(permitted: false).isOffered)
        #expect(!store(built: false).isOffered)
    }

    @Test func startsWithMapLibre() {
        #expect(settings.engine == .maplibre)
        #expect(store().current == .maplibre)
    }

    @Test func aFailureGoesBackToMapLibreOnceUntilChosenAgain() {
        var reports = 0
        let store = store { reports += 1 }
        store.choose(.ressel)
        #expect(store.current == .ressel)
        store.resselFailed()
        store.resselFailed()
        #expect(store.current == .maplibre && settings.engine == .maplibre && reports == 1)
        #expect(store.isOffered)
        store.choose(.ressel)
        #expect(store.current == .ressel)
    }

    @Test func losingThePermissionGivesUpTheChoice() {
        settings.engine = .ressel
        let store = store(permitted: false)
        store.offerChanged(from: false, to: false)
        #expect(settings.engine == .ressel && store.current == .maplibre)
        store.offerChanged(from: true, to: false)
        #expect(settings.engine == .maplibre)
    }

    @Test func thePaletteOffersBothEnginesOnlyWithAChoice() {
        func command(_ store: MapEngineStore) -> PaletteCommand? {
            CommandCatalog.commands(map: settings, engines: store).first { $0.id == "chooseMapEngine" }
        }
        #expect(command(store(permitted: false))?.isAvailable() == false)
        let offered = command(store())
        #expect(offered?.isAvailable() == true)
        #expect(offered?.arguments.first?.options().map(\.value) == ["maplibre", "ressel"])
        offered?.run(["ressel"])
        #expect(settings.engine == .ressel)
    }
}
