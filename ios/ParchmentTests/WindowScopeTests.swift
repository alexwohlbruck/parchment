import Foundation
import ParchmentKit
import Testing
import UIKit
@testable import Parchment

@MainActor
struct WindowScopeTests {
    @Test func windowsNavigateIndependently() {
        let first = WindowScope()
        let second = WindowScope()
        first.router.push(.collection(id: "c1"))
        second.router.push(.directions())

        #expect(first.router.route == .collection(id: "c1"))
        #expect(second.router.route == .directions())
        second.router.back()
        #expect(second.router.route == .map)
        #expect(first.router.route == .collection(id: "c1"))
    }

    @Test func windowsKeepTheirOwnMapSearchAndDirections() {
        let first = WindowScope()
        let second = WindowScope()
        first.map.selectedPlace = SelectedPlace(owner: .map, center: Coordinates(lat: 1, lng: 2))
        first.directions.waypoints[0].point = Coordinates(lat: 3, lng: 4)
        first.search.begin(.searchResults(SearchQuery(query: "cafe")))

        #expect(second.map.selectedPlace == nil)
        #expect(second.directions.waypoints[0].point == nil)
        #expect(second.search.route == nil)
        #expect(first.contextMenu !== second.contextMenu)
        #expect(first.places !== second.places)
    }

    @Test func sharedFollowsTheFrontmostWindow() {
        let registry = WindowRegistry.shared
        let first = registry.makeScope()
        let second = registry.makeScope()
        registry.attach(first, to: UIWindow())
        registry.attach(second, to: UIWindow())
        defer {
            registry.detach(first)
            registry.detach(second)
        }

        registry.activate(first)
        #expect(Router.shared === first.router)
        #expect(MapStore.shared === first.map)
        registry.activate(second)
        #expect(Router.shared === second.router)
        #expect(DirectionsStore.shared === second.directions)
    }

    @Test func closingAWindowHandsFrontmostToTheNext() {
        let registry = WindowRegistry()
        let first = registry.makeScope()
        let second = registry.makeScope()
        registry.attach(first, to: UIWindow())
        registry.attach(second, to: UIWindow())
        registry.activate(second)

        registry.detach(second)
        #expect(registry.active === first)
        #expect(registry.scopes.count == 1)
    }

    @Test func theMacsSettingsLinksOpenInTheSettingsWindowAndItsOtherLinksInTheMapWindow() {
        let registry = WindowRegistry.shared
        let map = registry.makeScope()
        registry.attach(map, to: UIWindow())
        registry.activate(map)
        let settings = Router.settingsWindow
        map.router.settingsHasOwnWindow = true
        settings.settingsHasOwnWindow = true
        defer {
            registry.detach(map)
            settings.settingsHasOwnWindow = AppPlatform.isMac
            settings.dismissSettings()
        }

        map.router.push(.settings)
        #expect(settings.isSettingsOpen)
        #expect(!map.router.isSettingsOpen)

        settings.push(.collection(id: "c1"))
        #expect(map.router.route == .collection(id: "c1"))
        #expect(settings.isSettingsOpen)
    }
}

@MainActor
struct GuidanceOwnershipTests {
    @Test func guidanceRunsInTheWindowThatClaimedIt() {
        let registry = WindowRegistry()
        let first = registry.makeScope()
        let second = registry.makeScope()
        registry.attach(first, to: UIWindow())
        registry.attach(second, to: UIWindow())

        registry.claimGuidance(for: first)
        registry.activate(second)
        #expect(registry.guidanceScope === first)
        #expect(registry.guidanceRunsElsewhere(than: second, isGuiding: true))
        #expect(!registry.guidanceRunsElsewhere(than: first, isGuiding: true))
        #expect(!registry.guidanceRunsElsewhere(than: second, isGuiding: false))
    }

    @Test func closingTheGuidingWindowLetsAnotherTakeIt() {
        let registry = WindowRegistry()
        let first = registry.makeScope()
        let second = registry.makeScope()
        registry.attach(first, to: UIWindow())
        registry.attach(second, to: UIWindow())
        registry.claimGuidance(for: first)

        registry.detach(first)
        #expect(registry.guidanceOwner == nil)
        #expect(!registry.guidanceRunsElsewhere(than: second, isGuiding: true))
        #expect(registry.guidanceScope === second)
    }

    @Test func movingGuidanceHandsItToTheNewWindow() {
        let registry = WindowRegistry()
        let first = registry.makeScope()
        let second = registry.makeScope()
        registry.claimGuidance(for: first)
        registry.claimGuidance(for: second)
        #expect(registry.guidanceRunsElsewhere(than: first, isGuiding: true))
        #expect(!registry.guidanceRunsElsewhere(than: second, isGuiding: true))
    }
}

struct WindowActivityTests {
    @Test func aWindowActivityCarriesItsPage() {
        let activity = WindowActivity.make(path: "/collection/c1")
        #expect(activity.activityType == WindowActivity.type)
        #expect(WindowActivity.path(activity) == "/collection/c1")
        #expect(WindowActivity.path(NSUserActivity(activityType: "other")) == nil)
    }

    @Test func aWindowKeepsItsCamera() {
        let camera = MapCamera(latitude: 35.2, longitude: -80.8, zoom: 12, bearing: 30, pitch: 45)
        #expect(WindowCamera.decode(WindowCamera.encode(camera)) == camera)
        #expect(WindowCamera.decode("") == nil)
        #expect(WindowCamera.decode("nonsense") == nil)
    }
}
