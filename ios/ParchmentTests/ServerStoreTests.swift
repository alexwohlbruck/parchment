import Foundation
import Testing
@testable import Parchment

struct ServerStoreTests {
    let development = URL(string: "http://localhost:5000")!
    let production = URL(string: "https://api.parchment.app")!
    let custom = URL(string: "https://maps.example.com")!

    private func store(_ defaults: UserDefaults = ephemeralDefaults()) -> ServerStore {
        ServerStore(defaults: defaults, presets: [development, production])
    }

    @Test func startsWithThePresetsOnTheFirst() {
        let servers = store()
        #expect(servers.saved == [development, production])
        #expect(servers.selected == development)
    }

    @Test func presetsCantBeRemoved() {
        let servers = store()
        servers.remove(development)
        servers.remove(production)
        #expect(servers.saved == [development, production])
        #expect(!servers.canRemove(production))
    }

    @Test func removingTheSelectedServerFallsBackToTheDefault() {
        let defaults = ephemeralDefaults()
        let servers = store(defaults)
        servers.select(custom)
        #expect(servers.canRemove(custom))

        servers.remove(custom)
        #expect(servers.saved == [development, production])
        #expect(servers.selected == development)
        #expect(defaults.string(forKey: "parchment-selected-server") == development.absoluteString)
    }

    @Test func customServersPersist() {
        let defaults = ephemeralDefaults()
        store(defaults).select(custom)
        let reloaded = store(defaults)
        #expect(reloaded.saved == [development, production, custom])
        #expect(reloaded.selected == custom)
    }
}
