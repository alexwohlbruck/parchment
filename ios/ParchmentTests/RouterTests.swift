import Testing
@testable import Parchment

struct RouterTests {
    @Test func contentViewsStackAndGoBack() {
        let router = Router()
        router.push(.library(tab: .collections))
        #expect(router.route.container == .contentSheet)
        #expect(!router.canGoBack)

        router.push(.collection(id: "c1"))
        #expect(router.canGoBack)
        router.back()
        #expect(router.route == .library(tab: .collections))

        router.back()
        #expect(router.route == .map)
        #expect(!router.isContentOpen)
    }

    @Test func switchingTabReplacesTheView() {
        let router = Router()
        router.push(.library(tab: .collections))
        router.replace(with: .library(tab: .trips))
        #expect(router.contentStack == [.library(tab: .trips)])
    }

    @Test func aMatchedCategoryTakesTheTextSearchsPlace() {
        let router = Router()
        let text = SearchResults.route(query: "coffee")
        let category = SearchResults.route(categoryId: "amenity/cafe", categoryName: "Coffee")
        router.push(.library(tab: .collections))
        router.push(text)
        router.replace(text, with: category)
        #expect(router.contentStack == [.library(tab: .collections), category])
        router.back()
        #expect(router.route == .library(tab: .collections))

        router.home()
        router.push(text)
        router.replace(text, with: category)
        #expect(router.contentStack == [category])
        #expect(!router.canGoBack)
    }

    @Test func replacingAClosedViewPushes() {
        let router = Router()
        router.push(.library(tab: .collections))
        router.replace(SearchResults.route(query: "coffee"), with: .collection(id: "c1"))
        #expect(router.contentStack == [.library(tab: .collections), .collection(id: "c1")])
    }

    @Test func settingsClosesTheContentSheetAndOpensAtItsPage() {
        let router = Router()
        router.permissions = { [PermissionId.rolesRead.rawValue] }
        router.push(.place(type: "node", id: "1"))
        router.open("/settings/roles/admin")
        #expect(!router.isContentOpen)
        #expect(router.isSettingsOpen)
        #expect(router.settingsPath == [.users, .roles, .roleDetail(id: "admin")])

        router.home()
        #expect(!router.isSettingsOpen)
        #expect(router.route == .map)
    }

    @Test func immersiveRoutesCoverTheSheetsAndGoBackToThem() {
        let router = Router()
        router.push(.directions())
        router.open("/navigate")
        #expect(router.route == .guidance)
        #expect(router.route.container == .immersive)
        router.back()
        #expect(router.route == .directions())
        #expect(RouteParser.route(from: "/street/s1").container == .hiddenUI)
        #expect(RouteParser.route(from: "/nope").container == .page)
    }

    @Test func streetViewMovesReplaceAndCloseInOneStep() {
        let router = Router()
        router.push(.place(type: "node", id: "1"))
        router.push(.street(id: "a"))
        router.push(.street(id: "b"))
        #expect(router.route == .street(id: "b"))
        #expect(router.isContentOpen)
        router.back()
        #expect(router.route == .place(type: "node", id: "1"))

        router.push(.routePreview)
        router.push(.street(id: "c"))
        router.back()
        #expect(router.route == .routePreview)
    }

    @Test func directionsQueryIsReplacedWithoutAHistoryEntry() {
        let router = Router()
        router.push(.directions())
        router.setQuery(DirectionsQuery(url: DirectionsUrlQuery(wp: ["1,2,A", "3,4,B"], mode: "walking")), for: .directions())
        #expect(router.contentStack.count == 1)
        #expect(router.route.directionsQuery?.url.wp == ["1,2,A", "3,4,B"])
        #expect(router.route.directionsQuery?.url.mode == "walking")
    }
}
