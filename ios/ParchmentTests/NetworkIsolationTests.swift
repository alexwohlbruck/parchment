@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's `isolation.test.ts` and `route-token.test.ts`, and the station narrowing under an isolated line.
struct NetworkIsolationTests {
    private let at = ServiceHour(day: 0, hour: 15)
    private var network: IsolationView { IsolationView(route: nil, dim: 0.25, at: at) }
    private var isolated: IsolationView { IsolationView(route: "A", dim: 0.25, at: at) }
    private var isA: JSONValue { Isolation.routeFilter("A", at: at) }

    @Test func leavesTheNetworkAtItsOwnOpacityAndFadesAGhost() {
        #expect(Isolation.opacity(.number(0.9), ghost: false, occluded: 0.28, view: network) == .number(0.9))
        #expect(Isolation.opacity(.number(0.9), ghost: true, occluded: 0.28, view: network) == .array([.string("*"), .number(0.9), .number(0.28)]))
    }

    @Test func dimsEveryRibbonWhenTheNetworkStepsBack() {
        var dimmed = network
        dimmed.networkDimmed = true
        #expect(Isolation.opacity(.number(0.9), ghost: false, occluded: 0.28, view: dimmed) == .array([.string("*"), .number(0.9), .number(0.25)]))
    }

    @Test func keepsTheIsolatedRouteAtFullStrengthAndDimsTheRestPerFeature() {
        let expected: JSONValue = .array([.string("*"), .number(0.9), .array([.string("case"), isA, .number(1), .number(0.25)])])
        #expect(Isolation.opacity(.number(0.9), ghost: false, occluded: 0.28, view: isolated) == expected)
    }

    @Test func boostsEachZoomStopKeepingTheInterpolateTopLevel() {
        let base: JSONValue = .array([.string("interpolate"), .array([.string("linear")]), .array([.string("zoom")]), .number(10), .number(1), .number(16), .number(4)])
        let boost: JSONValue = .array([.string("case"), isA, .number(Isolation.width), .number(Isolation.thin)])
        let out = Isolation.width(base, view: isolated)
        #expect(out == .array([.string("interpolate"), .array([.string("linear")]), .array([.string("zoom")]),
                                .number(10), .array([.string("*"), .number(1), boost]), .number(16), .array([.string("*"), .number(4), boost])]))
        #expect(Isolation.width(base, view: network) == base)
    }

    @Test func leavesALegacyFunctionWidthAlone() {
        let legacy: JSONValue = .object(["stops": .array([.array([.number(10), .number(1)])])])
        #expect(Isolation.width(legacy, view: isolated) == legacy)
    }

    @Test func centresTheIsolatedRouteOnItsOwnTrack() {
        let base: JSONValue = .array([.string("interpolate"), .array([.string("linear")]), .array([.string("zoom")]), .number(11), .number(2), .number(14), .number(4)])
        guard case .array(let items) = Isolation.offset(base, view: isolated) else { Issue.record("no offset"); return }
        #expect(items[4] == .array([.string("case"), isA, .number(0), .number(2)]))
        #expect(Isolation.offset(nil, view: isolated) == nil)
    }

    @Test func matchesOnlyTheExactTokenWithNoHour() {
        #expect(Isolation.routeFilter("A", at: nil) == .array([.string("in"), .string(",A,"),
            .array([.string("concat"), .string(","), .array([.string("coalesce"), .array([.string("get"), .string("routes")]), .string("")]), .string(",")])]))
    }

    @Test func dimsLessInDark() {
        #expect(Isolation.dim(dark: false) == 0.25)
        #expect(Isolation.dim(dark: true) == 0.42)
    }

    // MARK: Route token

    private let subway = [Coordinates(lat: 40.75, lng: -73.99), Coordinates(lat: 40.76, lng: -73.99)]
    private let upstate = [Coordinates(lat: 41.5, lng: -73.5), Coordinates(lat: 41.6, lng: -73.4)]
    private var ribbons: [(routes: String, lines: [[Coordinates]])] {
        [("2,3", [subway]), ("f3:2", [upstate]), ("12", [subway]), ("2", [[subway[0]]])]
    }

    @Test func findsTheBareIdAndItsFeedPrefixedFormsNeverALongerId() {
        #expect(Isolation.candidates(ribbons, routeId: "2", along: []).map(\.token).sorted() == ["2", "f3:2"])
        #expect(Isolation.candidates(ribbons, routeId: "Z", along: subway).isEmpty)
    }

    @Test func addsUpCoverageAcrossAToken() {
        #expect(Isolation.candidates(ribbons, routeId: "2", along: subway) == [
            .init(token: "2", exact: true, covered: 4), .init(token: "f3:2", exact: false, covered: 0),
        ])
    }

    @Test func letsThePathChooseBetweenFeedsThatShareAnId() {
        #expect(Isolation.pick(Isolation.candidates(ribbons, routeId: "2", along: subway)) == "2")
        #expect(Isolation.pick(Isolation.candidates(ribbons, routeId: "2", along: upstate)) == "f3:2")
        #expect(Isolation.pick(Isolation.candidates(ribbons, routeId: "2", along: [])) == nil)
    }

    // MARK: Station layers

    @Test func showsTheNarrowedStopsFromZ0WithDotsAsWideAsTheLineAndRestoresThem() {
        let markers: [String: JSONValue] = ["id": .string("portolan-station-markers"), "minzoom": .number(11),
                                            "layout": .object(["icon-size": .array([.string("interpolate"), .array([.string("linear")]), .array([.string("zoom")]), .number(11), .number(0.38)])])]
        let narrowed = Isolation.narrowedSymbol(markers, narrowed: true)
        #expect(narrowed?["minzoom"] == .number(0))
        #expect(narrowed?["layout"]?["icon-size"] == .array([.string("interpolate"), .array([.string("linear")]), .array([.string("zoom")]), .number(11),
                                                             .array([.string("*"), .number(0.38), .number(2)])]))
        #expect(Isolation.narrowedSymbol(markers, narrowed: false)?["minzoom"] == .number(11))
        let strip = JSONValue.array([.string("step"), .array([.string("zoom")]), .string(""), .number(13.5), .string("brow")])
        let labels: [String: JSONValue] = ["id": .string("portolan-station-labels"), "minzoom": .number(11), "layout": .object(["icon-image": strip])]
        #expect(Isolation.narrowedSymbol(labels, narrowed: true)?["layout"]?["icon-image"]
            == .array([.string("step"), .array([.string("zoom")]), .string(""), .number(0), .string("brow")]))
        #expect(Isolation.narrowedSymbol(["id": .string("portolan-cats")], narrowed: true) == nil)
    }
}
