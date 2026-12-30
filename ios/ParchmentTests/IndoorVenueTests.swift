import Testing
@testable import Parchment
import ParchmentKit

struct IndoorVenueTests {
    @Test func listsTheTopFloorFirstNamedByTheSignsWhereItCan() {
        #expect(IndoorVenue.levels("0;-1;1;-0.5", names: "0=Concourse;1=Mezz") == [
            IndoorLevel(level: 1, name: "Mezz"), IndoorLevel(level: 0, name: "Concourse"),
            IndoorLevel(level: -0.5, name: "-0.5"), IndoorLevel(level: -1, name: "B1"),
        ])
        #expect(IndoorVenue.levels("-2", names: "-2=LL") == [IndoorLevel(level: -2, name: "LL")])
        #expect(IndoorVenue.levels("0;2", names: "") == [IndoorLevel(level: 2, name: "2"), IndoorLevel(level: 0, name: "G")])
    }

    @Test func keepsOnlyTheNamesSignsGiveNotTheFallbackNumbers() {
        #expect(IndoorVenue.signedNames(IndoorVenue.levels("0;-1;-2", names: "-1=Mezzanine")) == [-1: "Mezzanine"])
    }

    @Test func aStepNamesTheLevelItLeadsToWhereTheSignsDo() {
        let step = StationGuidance.Step(type: "stairs", instruction: "Take the stairs down", duration: 20, levelChange: -1, toLevel: -1)
        #expect(StationGuidance.stepLevelLabel(step, names: [-1: "Mezzanine"]) == "Mezzanine")
        #expect(StationGuidance.stepLevelLabel(step, names: [:]) == StationGuidance.levelChangeText(-1))
    }
}
