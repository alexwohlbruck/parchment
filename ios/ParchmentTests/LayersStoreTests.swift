import Foundation
import Testing
@testable import Parchment

/// The layers, appearance and map settings stores together, from a cached template set.
@MainActor
struct LayersStoreTests {
    private let server = URL(string: "http://127.0.0.1:9")!
    private let defaults: UserDefaults
    private let cacheFile: URL

    init() {
        let suite = "layers-store-tests-\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: suite)!
        cacheFile = FileManager.default.temporaryDirectory.appending(path: "\(suite)/sources.json")
    }

    private func store() async throws -> (LayersStore, LayerAppearanceStore) {
        let group = { (id: String, parent: String?, basemapGroup: String?) in
            LayerGroupTemplate(templateId: id, name: id, showInLayerSelector: true, visible: false, order: 0,
                               parentGroupId: parent, basemapGroup: basemapGroup)
        }
        let layer = { (id: String, group: String) in
            LayerTemplate(templateId: id, name: id, type: "custom", showInLayerSelector: true, visible: false, order: 0, groupId: group, isSubLayer: true)
        }
        let sources = LayerSources(
            server: server,
            configuredIntegrations: [],
            templates: DefaultTemplates(
                layers: [layer("lanes", "default:group:cycling:cycleways"), layer("comfort", "default:group:bike-suitability")],
                groups: [
                    group("default:group:cycling", nil, nil),
                    group("default:group:cycling:cycleways", "default:group:cycling", "cycling"),
                    group("default:group:bike-suitability", "default:group:cycling", nil),
                ]
            ),
            state: []
        )
        try FileManager.default.createDirectory(at: cacheFile.deletingLastPathComponent(), withIntermediateDirectories: true)
        try JSONEncoder().encode(sources).write(to: cacheFile)
        let layers = LayersStore(service: LayersService(api: ApiClient(timeout: 1), cacheFile: cacheFile), defaults: defaults)
        await layers.load(server: server, signedIn: true)
        let table: LayerAppearanceTable = [
            "default:group:cycling": [
                LayerAppearance(id: "infrastructure", name: "i", groupIds: ["default:group:cycling:cycleways"], swatch: []),
                LayerAppearance(id: "suitability", name: "c", groupIds: ["default:group:bike-suitability"], swatch: []),
            ],
        ]
        return (layers, LayerAppearanceStore(layers: layers, table: table, defaults: defaults))
    }

    private func visible(_ store: LayersStore, _ id: String) -> Bool {
        store.library.layers.first { $0.id == id }?.visible ?? false
    }

    @Test func cyclingSwitchesItsAppearanceAndTheGreenSurface() async throws {
        let (layers, appearances) = try await store()
        #expect(layers.library.groups.count == 3)

        appearances.setLayerVisible("default:group:cycling", true)
        #expect(visible(layers, "lanes"))
        #expect(!visible(layers, "comfort"))
        #expect(layers.library.basemapGroups["cycling"] == true)

        appearances.setAppearance("suitability", of: "default:group:cycling")
        #expect(!visible(layers, "lanes"))
        #expect(visible(layers, "comfort"))
        #expect(layers.library.basemapGroups["cycling"] == false)

        appearances.setLayerVisible("default:group:cycling", false)
        #expect(!visible(layers, "lanes"))
        #expect(!visible(layers, "comfort"))

        let relaunched = LayerAppearanceStore(layers: layers, table: appearances.table, defaults: defaults)
        #expect(relaunched.appearance(of: "default:group:cycling")?.id == "suitability")
    }

    @Test func visibilityLivesOnTheDevice() async throws {
        let (layers, _) = try await store()
        layers.setGroupVisible("default:group:cycling", true)
        let relaunched = LayersStore(service: LayersService(api: ApiClient(timeout: 1), cacheFile: cacheFile), defaults: defaults)
        await relaunched.load(server: server, signedIn: true)
        #expect(relaunched.isVisible(groupId: "default:group:cycling:cycleways"))
    }

    @Test func theCacheBelongsToItsServer() async throws {
        let (layers, _) = try await store()
        await layers.load(server: URL(string: "http://127.0.0.1:8")!, signedIn: true)
        #expect(layers.library.groups.isEmpty)
    }
}

struct MapSettingsTests {
    private func settings() -> MapSettingsStore {
        MapSettingsStore(defaults: UserDefaults(suiteName: "map-settings-\(UUID().uuidString)")!)
    }

    @Test func terrainAndBuildingsAreCoupled() {
        let map = settings()
        map.buildings3d = false
        #expect(!map.terrain3d)
        map.terrain3d = true
        #expect(map.buildings3d)
    }

    @Test func labelsRowSetsRoadAndPlaceLabelsOnly() {
        let map = settings()
        map.labels = false
        #expect(!map.roadLabels && !map.placeLabels)
        #expect(map.transitLabels)
        map.roadLabels = true
        #expect(map.labels)
    }

    @Test func settingsPersist() {
        let defaults = UserDefaults(suiteName: "map-settings-\(UUID().uuidString)")!
        let map = MapSettingsStore(defaults: defaults)
        map.basemap = .hybrid
        map.indoorMaps = false
        let relaunched = MapSettingsStore(defaults: defaults)
        #expect(relaunched.basemap == .hybrid)
        #expect(!relaunched.indoorMaps)
    }
}

/// Which endpoints the layers come from, signed in and out (09 · *Layer templates*).
@MainActor
struct LayersServiceTests {
    private let server = URL(string: "http://layers.test")!
    private let cacheFile = FileManager.default.temporaryDirectory.appending(path: "layers-service-\(UUID().uuidString)/sources.json")

    private func service() -> (LayersService, StubServer.Stub) {
        let (api, stub) = StubServer.client { request in
            switch request.url?.path() {
            case "/integrations/configured": StubServer.Reply(json: #"[{"id":"sys-1","integrationId":"esri","scheme":"system"}]"#)
            case "/library/layers/defaults": StubServer.Reply(json: #"{"layers":[],"groups":[]}"#)
            case "/library/layers/default-state": StubServer.Reply(json: "[]")
            default: StubServer.Reply(status: 404)
            }
        }
        return (LayersService(api: api, cacheFile: cacheFile), stub)
    }

    @Test func signedOutFetchesOnlyThePublicEndpoints() async throws {
        let (service, stub) = service()
        let sources = try await service.fetch(server: server, signedIn: false)
        #expect(sources.configuredIntegrations == ["esri"])
        #expect(sources.state.isEmpty)
        #expect(Set(stub.requests.compactMap { $0.url?.path() }) == ["/integrations/configured", "/library/layers/defaults"])
    }

    @Test func signedInAlsoFetchesTheState() async throws {
        let (service, stub) = service()
        _ = try await service.fetch(server: server, signedIn: true)
        #expect(stub.requests.contains { $0.url?.path() == "/library/layers/default-state" })
        #expect(!stub.requests.contains { $0.url?.path() == "/integrations/available" })
    }
}
