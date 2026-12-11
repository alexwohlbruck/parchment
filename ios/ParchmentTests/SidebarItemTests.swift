@testable import Parchment
import Testing

struct SidebarItemTests {
    @Test func aPageSelectsItsOwnRow() {
        #expect(SidebarItem(route: .directions()) == .directions)
        #expect(SidebarItem(route: .lookout) == .lookout)
        #expect(SidebarItem(route: .library(tab: .layers)) == .layers)
    }

    @Test func aPageOpenedFromARowKeepsItSelected() {
        #expect(SidebarItem(route: .trip(id: "t1")) == .directions)
        #expect(SidebarItem(route: .collection(id: "c1")) == .collections)
        #expect(SidebarItem(route: .routeDetail(id: "r1")) == .routes)
        #expect(SidebarItem(route: .friendDetail(handle: "ana")) == .lookout)
    }

    @Test func placesAndSearchSelectNothing() {
        #expect(SidebarItem(route: .map) == nil)
        #expect(SidebarItem(route: .notFound(path: "/x")) == nil)
    }
}
