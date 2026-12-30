import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

private func layer(_ id: String, visible: Bool = true) -> JSONValue {
    ["id": .string(id), "kind": "data", "name": .string(id), "visible": .bool(visible), "render": "points", "data": ["type": "FeatureCollection", "features": []]]
}
private func mark(_ id: String, _ tool: String = "pin", _ positions: JSONValue = [[0, 0]]) -> JSONValue {
    ["id": .string(id), "tool": .string(tool), "positions": positions]
}
private func group(_ id: String, _ children: [String], visible: Bool = true) -> JSONValue {
    ["id": .string(id), "name": .string(id), "visible": .bool(visible), "children": .array(children.map(JSONValue.string))]
}
private func body(layers: [JSONValue] = [], annotations: [JSONValue] = [], groups: [JSONValue]? = nil, order: [String]? = nil) -> CanvasBody {
    var json: [String: JSONValue] = ["layers": .array(layers), "annotations": .array(annotations)]
    if let groups { json["groups"] = .array(groups) }
    if let order { json["order"] = .array(order.map(JSONValue.string)) }
    return CanvasBody(json)
}
private func ids(_ entries: [CanvasStack.Entry]) -> [String] { entries.map(\.id) }
private func drawn(_ body: CanvasBody) -> [String] {
    CanvasStack.drawOrder(CanvasStack.entries(body)).map { "\($0.item.id)\($0.visible ? "" : "-hidden")" }
}

/// The web's `canvas-stack.test.ts`.
struct CanvasStackTests {
    @Test func withoutAnOrderEveryLayerThenEveryMark() {
        #expect(ids(CanvasStack.entries(body(layers: [layer("a")], annotations: [mark("m")]))) == ["a", "m"])
    }

    @Test func readsTheOrderAndPutsUnknownsOnTop() {
        let b = body(layers: [layer("a"), layer("b")], annotations: [mark("m")], order: ["m", "a", "gone"])
        #expect(ids(CanvasStack.entries(b)) == ["m", "a", "b"])
    }

    @Test func groupsDrawTheirContentsInPlaceAndHideThem() {
        let b = body(layers: [layer("a"), layer("b"), layer("c")], groups: [group("g", ["b"], visible: false)], order: ["a", "g", "c"])
        #expect(drawn(b) == ["a", "b-hidden", "c"])
    }

    @Test func aNestedGroupStaysInItsParent() {
        let b = body(layers: [layer("a")], groups: [group("outer", ["inner"]), group("inner", ["a"], visible: false)], order: ["outer"])
        #expect(ids(CanvasStack.entries(b)) == ["outer"])
        #expect(drawn(b) == ["a-hidden"])
        #expect(CanvasStack.groupOptions(CanvasStack.entries(b)).map { "\($0.id):\($0.depth)" } == ["outer:0", "inner:1"])
    }

    @Test func terminatesOnAGroupHoldingItself() {
        let b = body(layers: [layer("a")], groups: [group("g", ["g", "a"])])
        #expect(drawn(b) == ["a"])
    }

    @Test func moveFilesIntoAGroupAndNeverLosesTheItem() {
        let b = body(layers: [layer("a"), layer("b")], groups: [group("g", [])], order: ["a", "b", "g"])
        let moved = CanvasStack.move(b, "a", to: "g", index: 0)
        #expect(moved.order == ["b", "g"])
        #expect(moved.groups.first?.children == ["a"])
        #expect(moved.layers.count == 2)
        let out = CanvasStack.move(moved, "a", to: nil, index: 99)
        #expect(out.order == ["b", "g", "a"])
        #expect(out.groups.first?.children == [])
    }

    @Test func aGroupCannotGoInsideItself() {
        let b = body(groups: [group("outer", ["inner"]), group("inner", [])], order: ["outer"])
        #expect(CanvasStack.move(b, "outer", to: "inner", index: 0) == b)
    }

    @Test func dissolvingPutsContentsWhereTheGroupWas() {
        let b = body(layers: [layer("a"), layer("b"), layer("c")], groups: [group("g", ["b", "c"])], order: ["a", "g"])
        let flat = CanvasStack.dissolve(b, "g")
        #expect(flat.order == ["a", "b", "c"])
        #expect(flat.groups.isEmpty)
    }

    @Test func removingTakesItOutOfItsGroup() {
        let b = body(layers: [layer("a")], groups: [group("g", ["a"])], order: ["g"])
        let removed = b.removingLayer("a")
        #expect(removed.groups.first?.children == [])
        #expect(removed.layers.isEmpty)
    }
}

/// The web's `canvas-body.test.ts`: edits replace, and fields the app doesn't know survive.
struct CanvasBodyTests {
    @Test func olderBodiesGainTheMarksBucket() {
        #expect(CanvasBody(["layers": []]).json["annotations"] == [])
    }

    @Test func unknownFieldsSurviveAnEditAtEveryLevel() {
        var top = body(layers: [layer("a")], annotations: [mark("m")]).json
        top["extra"] = "kept"
        var item = layer("a").objectValue!
        item["future"] = ["deep": true]
        top["layers"] = [.object(item)]
        var annotation = mark("m").objectValue!
        annotation["later"] = 3
        top["annotations"] = [.object(annotation)]
        let edited = CanvasBody(top).patchingLayer("a") { $0.visible = false }.patchingAnnotation("m") { $0.label = "Lunch" }
        #expect(edited.json["extra"] == "kept")
        #expect(edited.layers[0].json["future"] == ["deep": true])
        #expect(edited.annotations[0].json["later"] == 3)
        #expect(edited.annotations[0].label == "Lunch")
    }

    @Test func newIdsSayWhatTheyAre() {
        let id = CanvasBody.newId("an")
        #expect(id.hasPrefix("an-") && id.count == 11)
    }

    @Test func addingFilesInTheDestinationAndOpensIt() {
        var g = group("g", []).objectValue!
        g["collapsed"] = true
        let b = body(groups: [.object(g)], order: ["g"]).adding(CanvasAnnotation(mark("m").objectValue!), in: "g")
        #expect(b.groups[0].children == ["m"])
        #expect(b.groups[0].collapsed == false)
    }
}

/// The web's `annotation-features.test.ts`, `annotation-geometry.test.ts` and `render/annotation-layers` cases.
struct CanvasFeatureTests {
    @Test func aPolygonClosesItsRing() {
        let feature = AnnotationFeatures.feature(CanvasAnnotation(mark("p", "polygon", [[0, 0], [1, 0], [1, 1]]).objectValue!))
        #expect(feature?["geometry"]?["coordinates"]?.arrayValue?.first?.arrayValue?.count == 4)
    }

    @Test func tooFewPositionsDrawNothing() {
        #expect(AnnotationFeatures.feature(CanvasAnnotation(mark("l", "line", [[0, 0]]).objectValue!)) == nil)
    }

    @Test func twoCornersMakeAnAxisAlignedRectangle() {
        #expect(AnnotationFeatures.rectangleRing([[0, 0], [2, 1]]) == [[0, 0], [2, 0], [2, 1], [0, 1], [0, 0]])
    }

    @Test func aThirdClickSetsTheDepth() {
        let ring = AnnotationFeatures.rectangleRing([[0, 0], [1, 0], [1, 1]])
        #expect(ring.count == 5)
        #expect(abs(ring[2][0] - 1) < 1e-9 && abs(ring[2][1] - 1) < 1e-6)
    }

    @Test func aCircleHas64StepsClosed() {
        var circle = mark("c", "circle").objectValue!
        circle["radiusMeters"] = 100
        let ring = AnnotationFeatures.feature(CanvasAnnotation(circle))?["geometry"]?["coordinates"]?.arrayValue?.first?.arrayValue
        #expect(ring?.count == 65)
    }

    @Test func aHiddenLabelDrawsEmpty() {
        var pin = mark("p").objectValue!
        pin["label"] = "Lunch"
        pin["labelVisible"] = false
        #expect(AnnotationFeatures.feature(CanvasAnnotation(pin))?["properties"]?["label"] == "")
    }

    @Test func runLayersNeedOneStrokePerStyleAndCap() {
        var dashed = mark("l1", "line", [[0, 0], [1, 1]]).objectValue!
        dashed["strokeStyle"] = "dashed"
        let needed = CanvasRenderPlan.runLayers([CanvasAnnotation(dashed), CanvasAnnotation(mark("l2", "line", [[0, 0], [1, 1]]).objectValue!),
                                                 CanvasAnnotation(mark("p", "polygon", [[0, 0], [1, 0], [1, 1]]).objectValue!)])
        #expect(needed.strokes.map { "\($0.style)|\($0.cap)" } == ["dashed|round", "solid|round"])
        #expect(needed.fill)
    }

    @Test func runsAreNamedAfterTheirBottomMarkAndSplitByLayers() {
        let b = body(layers: [layer("a")], annotations: [mark("m1"), mark("m2"), mark("m3")], order: ["m1", "a", "m2", "m3"])
        let plan = CanvasRenderPlan.plan([.init(id: "c", body: b)], key: "map", context: .init(dark: false))
        #expect(plan.sources.map(\.id) == ["canvas-map-c-annotations:m1-source", "canvas-map-c-a-source", "canvas-map-c-annotations:m2-source"])
    }

    @Test func contentBoundsCoverVisibleMarks() {
        let b = body(annotations: [mark("a", "pin", [[1, 2]]), mark("b", "pin", [[3, 4]])])
        #expect(CanvasView.contentBounds(b) == [1, 2, 3, 4])
    }
}

/// The web's `data-presets.test.ts` and `style-expressions` cases.
struct DataPresetTests {
    @Test func categoryColoursMatchThenFallBack() {
        let expression = DataPresets.colorExpression(["kind": "category", "property": "k", "categories": [["value": "a", "color": "#111111"]],
                                                      "otherColor": "#222222"])
        #expect(expression == ["match", ["to-string", ["get", "k"]], "a", "#111111", "#222222"])
    }

    @Test func pointsWithALabelGetALabelLayer() {
        let presets = DataPresets.layers(render: "points", sourceId: "s", style: ["labelProperty": "name"])
        #expect(presets.map(\.suffix) == ["-points", "-labels"])
    }

    @Test func clustersMoveTheFilterOntoTheSource() {
        let style: [String: JSONValue] = ["cluster": true, "filter": ["kind": "category", "property": "k", "mode": "include", "values": ["a"]]]
        #expect(DataPresets.source(render: "points", style: style)["filter"] != nil)
        #expect(DataPresets.layers(render: "points", sourceId: "s", style: style).map(\.suffix) == ["-clusters", "-cluster-count", "-points"])
    }

    @Test func heatmapRampFadesFromTransparent() {
        let expression = ColorRamps.heatmapExpression(nil).arrayValue ?? []
        #expect(expression[4] == "rgba(0,0,0,0)")
        #expect(expression.last == "rgba(239,68,68,0.9)")
    }
}

/// The web's `feature-inspection.test.ts`.
struct CanvasInspectionTests {
    @Test func labelsReadAsWords() {
        #expect(CanvasInspection.label("opening_hours") == "Opening hours")
        #expect(CanvasInspection.label("streetName") == "Street name")
    }

    @Test func hidesStylingAndIds() {
        #expect(CanvasInspection.isHidden("marker-color") && CanvasInspection.isHidden("_internal") && !CanvasInspection.isHidden("name"))
    }

    @Test func titlesByNameAndFormatsValues() {
        let feature = CanvasInspection.inspect(["name": "Waterbean", "website": "https://www.example.com/", "year": 1999, "open": true],
                                               locale: Locale(identifier: "en_US"))
        #expect(feature.title == "Waterbean")
        #expect(feature.rows.map(\.value.text) == ["Yes", "example.com", "1999"])
    }
}

struct OfflineCanvasTests {
    private let metadata = CanvasMetadata(name: "Weekend in Brooklyn", description: nil, icon: "map", iconColor: nil)
    private let body: [String: JSONValue] = ["layers": .array([])]

    @Test func aSharedCanvasMadeOfflineReadsLikeAServerOne() {
        let canvas = CanvasesStore.local(metadata, scheme: .serverKey, body: body, userId: "u1")
        #expect(OfflineId.isOffline(canvas.id))
        #expect(canvas.metadata.name == "Weekend in Brooklyn")
        #expect(canvas.body == body)
    }

    @Test func aPrivateCanvasMadeOfflineKeepsItsContentOffTheCachedRow() {
        let canvas = CanvasesStore.local(metadata, scheme: .userE2ee, body: body, userId: "u1")
        #expect(canvas.row["name"] == nil)
        #expect(canvas.row["body"] == nil)
        #expect(canvas.metadata.name == "Weekend in Brooklyn")
        #expect(canvas.body == body)
    }
}
