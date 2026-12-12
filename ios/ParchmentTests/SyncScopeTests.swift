import Testing
@testable import Parchment

struct SyncScopeTests {
    private func json(_ text: String) -> JSONValue {
        try! JSONDecoder().decode(JSONValue.self, from: Data(text.utf8))
    }

    @Test func overlayTakesOnlyTheNamedFields() {
        #expect(SyncScope.overlayPaths(json(#"{"radius":1,"accentColor":"blue"}"#), json(#"{"radius":0.5,"accentColor":"red"}"#), paths: ["radius"])
            == json(#"{"radius":0.5,"accentColor":"blue"}"#))
    }

    @Test func overlayReachesIntoNestedSlices() {
        let device = json(#"{"general":{"avoidTolls":true},"mode":{"walking":{"speed":4},"cycling":{"speed":15}}}"#)
        let account = json(#"{"general":{},"mode":{"walking":{"speed":5},"cycling":{"speed":20}}}"#)
        #expect(SyncScope.overlayPaths(device, account, paths: ["mode.walking"])
            == json(#"{"general":{"avoidTolls":true},"mode":{"walking":{"speed":5},"cycling":{"speed":15}}}"#))
    }

    @Test func overlayDropsAFieldTheSourceLacksAndBuildsAMissingSection() {
        #expect(SyncScope.overlayPaths(json(#"{"radius":1,"uiTheme":"glass"}"#), json("{}"), paths: ["radius"]) == json(#"{"uiTheme":"glass"}"#))
        #expect(SyncScope.overlayPaths(nil, json(#"{"radius":1}"#), paths: ["radius"]) == json(#"{"radius":1}"#))
    }

    @Test func emptyPathTakesTheWholeSourceAndNoPathsLeaveTheTarget() {
        #expect(SyncScope.overlayPaths(json(#"["bus"]"#), json(#"["rail"]"#), paths: [""]) == json(#"["rail"]"#))
        #expect(SyncScope.overlayPaths(json(#"["bus"]"#), nil, paths: [""]) == nil)
        #expect(SyncScope.overlayPaths(json(#"{"radius":1}"#), json(#"{"radius":0}"#), paths: []) == json(#"{"radius":1}"#))
    }

    @Test func pathsUnderAreRelativeToThePrefix() {
        let keys = ["app.theme.radius", "app.themeExtra", "navigation.routing.mode.walking", "navigation.speech"]
        #expect(SyncScope.pathsUnder(keys, prefix: "app.theme") == ["radius"])
        #expect(SyncScope.pathsUnder(keys, prefix: "navigation.routing") == ["mode.walking"])
        #expect(SyncScope.pathsUnder(keys, prefix: "navigation.speech") == [""])
    }

    @Test func sameValueIgnoresKeyOrderButNotListOrder() {
        #expect(SyncScope.sameValue(json(#"{"a":1,"b":{"c":[1,2]}}"#), json(#"{"b":{"c":[1,2]},"a":1}"#)))
        #expect(!SyncScope.sameValue(json(#"{"b":{"c":[1,2]}}"#), json(#"{"b":{"c":[2,1]}}"#)))
        #expect(!SyncScope.sameValue(json(#"{"a":1}"#), json(#"{"a":1,"b":2}"#)))
        #expect(!SyncScope.sameValue(nil, json("{}")))
    }

    @Test func pickValidKeepsKnownUsableSettings() {
        let validators: [String: SettingValidators.Validator] = [
            "basemap": SettingValidators.oneOf(["standard", "satellite"]), "labels": SettingValidators.isBoolean,
        ]
        #expect(SettingValidators.pickValid(validators, json(#"{"basemap":"satellite","labels":false}"#))
            == ["basemap": .string("satellite"), "labels": .bool(false)])
        #expect(SettingValidators.pickValid(validators, json(#"{"basemap":"lunar","labels":"yes","zoom":4}"#)).isEmpty)
        #expect(SettingValidators.pickValid(validators, .null).isEmpty)
        #expect(SettingValidators.pickValid(validators, .string("satellite")).isEmpty)
        #expect(SettingValidators.isStringArray(json(#"["a","b"]"#)))
        #expect(!SettingValidators.isStringArray(json(#"["a",1]"#)))
    }
}

import Foundation
import ParchmentKit
