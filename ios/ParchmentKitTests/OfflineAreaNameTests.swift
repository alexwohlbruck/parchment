import Testing
@testable import ParchmentKit

@Suite struct OfflineAreaNameTests {
    private func area(_ name: String, _ type: String?) -> OfflineAreaName.Container { .init(name: name, placeType: type) }

    @Test func takesTheSmallestTownLikeAreaAroundTheCentre() {
        let containers = [area("Tompkins Square Park", "Park"), area("Manhattan", "Borough"), area("New York", "City")]
        #expect(OfflineAreaName.pick(containers: containers, neighborhood: nil, locality: "New York", region: "NY") == "Manhattan")
    }

    @Test func fallsBackToTheAddressNeighbourhoodBeforeItsTown() {
        let containers = [area("Mecklenburg County", "County")]
        #expect(OfflineAreaName.pick(containers: containers, neighborhood: "NoDa", locality: "Charlotte", region: "NC") == "NoDa")
        #expect(OfflineAreaName.pick(containers: [], neighborhood: "", locality: "Charlotte", region: "NC") == "Charlotte")
        #expect(OfflineAreaName.pick(containers: [], neighborhood: nil, locality: nil, region: nil) == nil)
    }

    @Test func keepsAFreeName() {
        #expect(OfflineAreaName.unique("NoDa", among: ["Charlotte"], dated: "Dec 12") == "NoDa")
    }

    @Test func datesANameAlreadyTaken() {
        #expect(OfflineAreaName.unique("Charlotte", among: ["Charlotte"], dated: "Dec 12") == "Charlotte · Dec 12")
        #expect(OfflineAreaName.unique("Charlotte", among: ["Charlotte", "Charlotte · Dec 12"], dated: "Dec 12") == "Charlotte · Dec 12 · 2")
    }
}
