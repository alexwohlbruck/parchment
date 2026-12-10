import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// Adopt and save, with the cases from the web's `app-preferences.store.test.ts` that apply to the synced sections.
@MainActor
struct PreferencesSyncTests {
    private let defaults: UserDefaults
    private let theme: ThemeStore
    private let map: MapSettingsStore
    private let app: AppStore
    private let deviceOnly: DeviceOnlyStore
    private let appearances: LayerAppearanceStore
    private let identity = IdentityStore()
    private let store: PreferencesStore
    private let saved: Saved

    final class Saved: @unchecked Sendable {
        var bodies: [JSONValue] = []
        var fails = false
    }

    init() {
        let suite = "preferences-sync-\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: suite)!
        theme = ThemeStore(defaults: defaults)
        map = MapSettingsStore(defaults: defaults)
        app = AppStore(defaults: defaults, locale: Locale(identifier: "de_DE"))
        deviceOnly = DeviceOnlyStore(defaults: defaults)
        appearances = LayerAppearanceStore(
            layers: LayersStore(defaults: defaults),
            table: ["default:group:cycling": [LayerAppearance(id: "standard", name: "standard", swatch: []), LayerAppearance(id: "comfort", name: "comfort", swatch: [])]],
            defaults: defaults
        )
        let saved = Saved()
        self.saved = saved
        let (client, _) = StubServer.client { request in
            if request.httpMethod == "PUT" {
                saved.bodies.append(try! JSONDecoder().decode(JSONValue.self, from: request.bodyData))
                if saved.fails { return .init(status: 503) }
            }
            return .init(json: "{}")
        }
        client.baseURL = URL(string: "https://test.parchment.app")!
        store = PreferencesStore(theme: theme, map: map, app: app, appearances: appearances, identity: identity, deviceOnly: deviceOnly,
                                 service: PreferencesService(api: client), debounce: .seconds(3600))
    }

    private func json(_ text: String) -> JSONValue {
        try! JSONDecoder().decode(JSONValue.self, from: Data(text.utf8))
    }

    private var full: JSONValue {
        json(#"""
        {"language":"en-US","unitSystem":"imperial","navigation":{},"ask":{},"app":{
          "theme":{"accentColor":"teal","colorScheme":"dark","radius":1,"uiTheme":"parchment"},
          "map":{"basemap":"satellite","mapStyle":"cupertino","roadLabels":false,"gridSnapMode":"all","projection":"albers"},
          "general":{"homeSheetStart":"library","floorNumbering":"one-based"},
          "layerAppearances":{"default:group:cycling":"comfort","default:group:nope":"x"}}}
        """#)
    }

    /// Lets the stores' observation callbacks run.
    private func settle() async {
        for _ in 0..<5 { await Task.yield() }
        try? await Task.sleep(for: .milliseconds(20))
    }

    private var lastApp: JSONValue? { saved.bodies.last?["app"] }

    @Test func takesTheAccountValuesWithoutEchoingThem() async {
        store.adopt(full)
        await settle()
        await store.sync.flush()

        #expect(theme.accentColor == .teal && theme.colorScheme == .dark)
        #expect(map.basemap == .satellite && map.mapStyle == "cupertino" && !map.roadLabels && map.gridSnapMode == .all)
        #expect(map.projection == .globe)
        #expect(app.homeSheetStart == .library && app.unitSystem == .imperial)
        #expect(appearances.chosen == ["default:group:cycling": "comfort"])
        #expect(saved.bodies.isEmpty)
    }

    @Test func savesAChangedSectionWholeAndKeepsFieldsOnlyTheWebHas() async {
        store.adopt(full)
        await store.sync.flush()
        saved.bodies = []

        theme.accentColor = .cobalt
        await settle()
        await store.sync.flush()

        #expect(saved.bodies.count == 1)
        #expect(lastApp?["theme"] == json(#"{"accentColor":"cobalt","colorScheme":"dark","radius":1,"uiTheme":"parchment"}"#))
        #expect(saved.bodies.last?["origin"]?.stringValue == PreferencesService.origin)
    }

    @Test func syncsWhenTheCompassShowsInTheMapSection() async {
        store.adopt(json(#"{"app":{"map":{"compass":"never"}}}"#))
        await store.sync.flush()
        #expect(map.compass == .never)
        saved.bodies = []

        map.chooseCompass(.always)
        await settle()
        await store.sync.flush()
        #expect(lastApp?["map"]?["compass"]?.stringValue == "always")

        store.adopt(json(#"{"app":{"map":{"compass":"while-zooming"}}}"#))
        #expect(map.compass == .always)
    }

    @Test func syncsAChosenZoomControlOnly() async {
        store.adopt(json(#"{"app":{"map":{}}}"#))
        await store.sync.flush()
        #expect(map.zoomControl == nil)
        saved.bodies = []

        map.zoomControl = .never
        await settle()
        await store.sync.flush()
        #expect(lastApp?["map"]?["zoom"]?.stringValue == "never")

        store.adopt(json(#"{"app":{"map":{"zoom":"always"}}}"#))
        #expect(map.zoomControl == .always)
        store.adopt(json(#"{"app":{"map":{"zoom":"while-active"}}}"#))
        #expect(map.zoomControl == .always)
    }

    @Test func keepsTheCompassDefaultOutOfTheAccountUntilItsChosen() async {
        store.adopt(json(#"{"app":{"map":{}}}"#))
        await store.sync.flush()
        map.basemap = .hybrid
        await settle()
        await store.sync.flush()
        #expect(lastApp?["map"]?["compass"] == nil)

        map.chooseCompass(.never)
        await settle()
        await store.sync.flush()
        #expect(lastApp?["map"]?["compass"]?.stringValue == "never")
    }

    @Test func deviceOnlySettingsAreNeitherTakenNorSent() async {
        map.mapStyle = "chart"
        deviceOnly.setDeviceOnly("app.map.mapStyle", true)
        store.adopt(full)
        await store.sync.flush()
        #expect(map.mapStyle == "chart")
        saved.bodies = []

        map.roadLabels = true
        await settle()
        await store.sync.flush()
        #expect(lastApp?["map"]?["mapStyle"] == .string("cupertino"))
        #expect(lastApp?["map"]?["roadLabels"] == .bool(true))

        deviceOnly.setDeviceOnly("app.map.mapStyle", false)
        await settle()
        await store.sync.flush()
        #expect(lastApp?["map"]?["mapStyle"] == .string("chart"))
    }

    @Test func theUnitSystemCanStayOnTheDevice() async {
        deviceOnly.setDeviceOnly("account.unitSystem", true)
        store.adopt(full)
        await store.sync.flush()
        #expect(app.unitSystem == .metric)
        #expect(saved.bodies.allSatisfy { $0["unitSystem"] == nil })
    }

    @Test func seedsSectionsTheAccountNeverSaved() async {
        theme.accentColor = .cobalt
        store.adopt(json(#"{"language":"en-US","unitSystem":"metric","app":{"theme":{"accentColor":"cobalt","colorScheme":"auto"}}}"#))
        await store.sync.flush()

        #expect(saved.bodies.count == 1)
        let app = lastApp?.objectValue ?? [:]
        #expect(Set(app.keys) == ["map", "general", "layerAppearances"])
        #expect(app["map"]?["northUpSnap"] == .bool(true))
    }

    @Test func keepsAnUnsavedEditWhenTheAccountChanges() async {
        store.adopt(full)
        await store.sync.flush()
        saved.bodies = []

        theme.accentColor = .cobalt
        await settle()
        store.adopt(full)
        await store.sync.flush()

        #expect(theme.accentColor == .cobalt)
        #expect(lastApp?["theme"]?["accentColor"] == .string("cobalt"))
    }

    @Test func aFailedSaveIsSentAgain() async {
        store.adopt(full)
        await store.sync.flush()
        saved.fails = true
        app.unitSystem = .metric
        await settle()
        await store.sync.flush()
        #expect(store.sync.pending["account.unitSystem"] == .string("metric"))

        saved.fails = false
        await store.sync.flush()
        #expect(saved.bodies.last?["unitSystem"] == .string("metric"))
        #expect(store.sync.pending.isEmpty)
    }

    @Test func aSaveInFlightAtSignOutNeverReachesTheNextAccount() async {
        store.adopt(full)
        await store.sync.flush()
        saved.fails = true
        app.unitSystem = .metric
        await settle()
        let flight = Task { await store.sync.flush() }
        store.signOut()
        await flight.value
        #expect(store.sync.pending.isEmpty)
        #expect(store.sync.account.isEmpty)

        saved.bodies = []
        theme.accentColor = .moss
        await settle()
        await store.sync.flush()
        #expect(saved.bodies.isEmpty)
    }

    @Test func adoptsAnotherDevicesPushButNotItsOwnEcho() {
        store.adopt(full)
        var pushed = full.objectValue!
        pushed["unitSystem"] = .string("metric")
        pushed["origin"] = .string(PreferencesService.origin)
        store.adoptPushed(.object(pushed))
        #expect(app.unitSystem == .imperial)

        pushed["origin"] = .string("another-device")
        store.adoptPushed(.object(pushed))
        #expect(app.unitSystem == .metric)
        #expect(store.sync.account["account.unitSystem"] == .string("metric"))
    }

    @Test func theRealtimeOwnerAdoptsOnlyWhileSignedIn() async throws {
        let events = RealtimeEvents()
        let (api, _) = StubServer.client { _ in
            .init(json: #"{"token":"t","user":{"id":"1","email":"a@b.c","firstName":null,"lastName":null,"alias":null,"picture":null}}"#)
        }
        let server = URL(string: "https://test.parchment.app")!
        api.baseURL = server
        let auth = AuthStore(server: server, storage: MemorySessionStorage(), api: api, defaults: ephemeralDefaults(),
                             scope: AccountScope(paths: temporaryPaths(), secure: MemorySecureStore()),
                             realtime: RealtimeService(mintTicket: { _ in "t" }, isOffline: { true }))
        PreferencesRealtime.register(events: events, preferences: store, auth: auth)
        store.adopt(full)
        var pushed = full.objectValue!
        pushed["unitSystem"] = .string("metric")

        events.dispatch("preferences:updated", .object(pushed))
        #expect(app.unitSystem == .imperial)

        try await auth.signIn(email: "a@b.c", code: "12345678")
        events.dispatch("preferences:updated", .object(pushed))
        #expect(app.unitSystem == .metric)
    }

    @Test func syncsTheRecoveryWordsStateThroughTheIdentity() async {
        var account = full.objectValue!
        var app = account["app"]!.objectValue!
        app["security"] = json(#"{"recoveryWordsSavedFor":"key-a","recoveryWordsRemindAfter":"2027-04-05T12:00:00.000Z"}"#)
        account["app"] = .object(app)
        store.adopt(.object(account))
        #expect(identity.recoveryWordsSavedFor == "key-a")
        #expect(identity.recoveryWordsRemindAfter == ISODate.parse("2027-04-05T12:00:00.000Z"))
        await settle()
        await store.sync.flush()
        #expect(saved.bodies.isEmpty)

        identity.snoozeReminder()
        await settle()
        await store.sync.flush()
        let sent = lastApp?["security"]
        #expect(sent?["recoveryWordsSavedFor"] == .string("key-a"))
        #expect(sent?["recoveryWordsRemindAfter"]?.stringValue.flatMap(ISODate.parse).map { $0 > .now } == true)
    }

    @Test func neverSendsSecurityThisDeviceHasNotSet() async {
        store.adopt(full)
        await settle()
        await store.sync.flush()
        theme.accentColor = .moss
        await settle()
        await store.sync.flush()
        #expect(lastApp?["security"] == nil)
        #expect(saved.bodies.allSatisfy { $0["app"]?["security"] == nil })
    }

    @Test func splitsAndJoinsTheWireFormat() {
        let sections = PreferencesStore.sections(full)
        #expect(sections["account.unitSystem"] == .string("imperial"))
        #expect(sections["app.general"]?["floorNumbering"] == .string("one-based"))
        let body = PreferencesStore.body(["account.unitSystem": .string("metric"), "app.general": json(#"{"homeSheetStart":"search"}"#)])
        #expect(body["unitSystem"] == .string("metric"))
        #expect(body["app"] == json(#"{"general":{"homeSheetStart":"search"}}"#))
    }
}

private extension URLRequest {
    /// URLProtocol hands over uploads as a stream.
    var bodyData: Data {
        if let httpBody { return httpBody }
        guard let stream = httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            if count <= 0 { break }
            data.append(buffer, count: count)
        }
        return data
    }
}
