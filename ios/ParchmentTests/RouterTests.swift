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

    @Test func settingsClosesTheContentSheetAndOpensAtItsPage() {
        let router = Router()
        router.push(.place(type: "node", id: "1"))
        router.open("/settings/roles/admin")
        #expect(!router.isContentOpen)
        #expect(router.isSettingsOpen)
        #expect(router.settingsPath == [.users, .roles, .roleDetail(id: "admin")])

        router.home()
        #expect(!router.isSettingsOpen)
        #expect(router.route == .map)
    }

    @Test func fullScreenRoutesCloseEverySheet() {
        let router = Router()
        router.push(.directions)
        router.open("/navigate")
        #expect(router.route == .guidance)
        #expect(router.route.container == .immersive)
        #expect(!router.isContentOpen)
        #expect(RouteParser.route(from: "/street/s1").container == .hiddenUI)
        #expect(RouteParser.route(from: "/nope").container == .page)
    }
}
