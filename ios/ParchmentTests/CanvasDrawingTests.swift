import Foundation
import Testing
@testable import Parchment
import ParchmentKit

private func annotation(_ tool: AnnotationTool, _ positions: [[Double]], _ extra: [String: JSONValue] = [:]) -> CanvasAnnotation {
    var json: [String: JSONValue] = ["id": "an-test0001", "tool": .string(tool.rawValue),
                                     "positions": .array(positions.map { .array($0.map(JSONValue.number)) })]
    for (key, value) in extra { json[key] = value }
    return CanvasAnnotation(json)
}

/// The web's `annotation-tools.test.ts`.
struct AnnotationToolsTests {
    @Test func aCircleKeepsItsRadiusAndOnlyItsCentre() {
        let edge = AnnotationGeometry.destination([0, 0], meters: 500, bearing: 90)
        let circle = AnnotationTools.create(.circle, [[0, 0], edge])
        #expect(circle.positions == [[0, 0]])
        #expect(abs((circle.radiusMeters ?? 0) - 500) < 0.5)
    }

    @Test func theCrosshairButtonNamesWhatThePlacementDoes() {
        #expect(AnnotationTools.crosshairAction(.line, placed: 2, closes: false) == .addPoint)
        #expect(AnnotationTools.crosshairAction(.polygon, placed: 3, closes: true) == .close)
        #expect(AnnotationTools.crosshairAction(.line, placed: 3, closes: true) == .addPoint)
        #expect(AnnotationTools.crosshairAction(.circle, placed: 0, closes: false) == .setCenter)
        #expect(AnnotationTools.crosshairAction(.circle, placed: 1, closes: false) == .setRadius)
        #expect(AnnotationTools.crosshairAction(.isochrone, placed: 0, closes: false) == .startHere)
    }

    @Test func addPointAtTheCrosshairPlacesAndClosesAsATapWould() {
        let drawing = CanvasDrawingStore()
        var committed: [CanvasAnnotation] = []
        drawing.onCommit = { committed.append($0) }
        drawing.arm(.polygon)
        for p in [[0.0, 0.0], [1, 0], [1, 1]] {
            drawing.aim(p, closes: false)
            drawing.placeAtCrosshair()
        }
        #expect(drawing.positions.count == 3)
        #expect(drawing.crosshairAction == .addPoint)
        drawing.aim([0.0001, 0], closes: true)
        #expect(drawing.crosshairAction == .close)
        drawing.placeAtCrosshair()
        #expect(committed.count == 1)
        #expect(committed.first?.positions.count == 3)
    }

    @Test func pointerInputHidesTheCrosshairButton() {
        let drawing = CanvasDrawingStore()
        drawing.arm(.line)
        drawing.placementMode = .tap
        #expect(drawing.crosshairAction == nil)
        drawing.arm(.doodle)
        drawing.placementMode = .crosshair
        #expect(drawing.crosshairAction == nil)
    }

    @Test func aNoteDefaultsToStickyYellow() {
        #expect(AnnotationTools.create(.note, [[0, 0]]).color == "citrine")
        #expect(AnnotationTools.create(.pin, [[0, 0]]).color == "compass")
    }

    @Test func onlyTheToolsOwnStyleIsWritten() {
        let pin = AnnotationTools.create(.pin, [[0, 0]], style: ["color": "coral", "fillOpacity": .number(0.5), "markerSize": .number(12)])
        #expect(pin.color == "coral")
        #expect(pin.markerSize == 12)
        #expect(pin.fillOpacity == nil)
    }

    @Test func autocompletingTools() {
        #expect(AnnotationTools.autocompletes(.rectangle))
        #expect(!AnnotationTools.autocompletes(.polygon))
        #expect(AnnotationTools.isComplete(.polygon, 3))
        #expect(!AnnotationTools.isComplete(.line, 1))
    }
}

/// The web's `annotation-geometry.test.ts`.
struct AnnotationGeometryTests {
    @Test func squaresARectangleOffItsBaseline() {
        let positions: [[Double]] = [[0, 0], [0.01, 0]]
        let constrained = AnnotationGeometry.constrain(.rectangle, positions, [0.008, 0.004])
        let baseline = AnnotationGeometry.distance(positions[0], positions[1])
        #expect(abs(AnnotationGeometry.distance(positions[1], constrained) - baseline) < 1)
    }

    @Test func keepsTheSquareOnTheCursorsSide() {
        let positions: [[Double]] = [[0, 0], [0.01, 0]]
        let above = AnnotationGeometry.constrain(.rectangle, positions, [0.008, 0.004])
        let below = AnnotationGeometry.constrain(.rectangle, positions, [0.008, -0.004])
        #expect(above[1].sign != below[1].sign)
    }

    @Test func holdsABaselineToARoundAngle() {
        let constrained = AnnotationGeometry.constrain(.rectangle, [[0, 0]], [0.01, 0.0004])
        #expect(Int(AnnotationGeometry.bearing([0, 0], constrained).rounded()) % 15 == 0)
    }

    @Test func roundsACircleToANiceRadius() {
        let rough = AnnotationGeometry.destination([0, 0], meters: 480, bearing: 90)
        let constrained = AnnotationGeometry.constrain(.circle, [[0, 0]], rough)
        #expect(abs(AnnotationGeometry.distance([0, 0], constrained) - 500) < 0.5)
    }

    @Test func leavesAPinWhereItWasPut() {
        #expect(AnnotationGeometry.constrain(.pin, [], [1, 2]) == [1, 2])
    }

    @Test func smoothingDropsAShakyHandsExtraPoints() {
        let shaky: [[Double]] = (0..<40).map { i -> [Double] in
            let jitter: Double = i % 2 == 1 ? 0.000004 : -0.000004
            return [Double(i) * 0.0001, jitter]
        }
        #expect(AnnotationGeometry.smoothStroke(shaky).count < shaky.count)
        let wavy: [[Double]] = (0..<60).map { i -> [Double] in [Double(i) * 0.0002, sin(Double(i) / 4) * 0.0004] }
        #expect(AnnotationGeometry.smoothStroke(wavy).count <= wavy.count)
    }

    @Test func mercatorLerpEndsOnItsEnds() {
        let a: [Double] = [-80, 35], b: [Double] = [-79, 36]
        let start = AnnotationGeometry.mercatorLerp(a, b, 0), end = AnnotationGeometry.mercatorLerp(a, b, 1)
        #expect(abs(start[0] - a[0]) < 1e-9 && abs(end[1] - b[1]) < 1e-9)
    }
}

/// The web's `annotation-nodes.test.ts`.
struct AnnotationNodesTests {
    @Test func aHandleForEveryPosition() {
        let nodes = AnnotationNodes.nodes(annotation(.line, [[0, 0], [1, 1], [2, 0]]))
        #expect(nodes.map(\.index) == [0, 1, 2])
        #expect(nodes.allSatisfy { $0.kind == .vertex })
    }

    @Test func aCircleGetsARadiusHandle() {
        let nodes = AnnotationNodes.nodes(annotation(.circle, [[0, 0]], ["radiusMeters": .number(500)]))
        #expect(nodes.map(\.kind) == [.vertex, .radius])
        #expect(abs(AnnotationGeometry.distance([0, 0], nodes[1].position) - 500) < 0.5)
    }

    @Test func theRadiusHandleResizesRatherThanMoves() {
        let circle = annotation(.circle, [[0, 0]], ["radiusMeters": .number(500)])
        let to = AnnotationGeometry.destination([0, 0], meters: 900, bearing: 90)
        let moved = AnnotationNodes.move(circle, AnnotationNodes.Node(index: -1, position: to, kind: .radius), to: to)
        #expect(abs((moved.radiusMeters ?? 0) - 900) < 0.5)
        #expect(moved.positions == [[0, 0]])
    }

    @Test func aPolygonsClosingEdgeHasAMidpoint() {
        let midpoints = AnnotationNodes.midpoints(annotation(.polygon, [[0, 0], [1, 0], [1, 1]]))
        #expect(midpoints.map(\.index) == [1, 2, 3])
        #expect(AnnotationNodes.midpoints(annotation(.rectangle, [[0, 0], [1, 0], [1, 1]])).isEmpty)
    }

    @Test func insertingAndRemovingVertices() {
        let line = annotation(.line, [[0, 0], [2, 0]])
        let inserted = AnnotationNodes.insert(line, at: 1, [1, 1])
        #expect(inserted.positions == [[0, 0], [1, 1], [2, 0]])
        #expect(AnnotationNodes.remove(inserted, at: 1)?.positions == [[0, 0], [2, 0]])
        #expect(AnnotationNodes.remove(line, at: 0) == nil)
        #expect(AnnotationNodes.remove(annotation(.polygon, [[0, 0], [1, 0], [1, 1]]), at: 0) == nil)
    }

    @Test func translatingCarriesTheRoutesPath() {
        let route = annotation(.route, [[0, 0], [1, 1]], ["routed": ["geometry": [[0, 0], [0.5, 0.2], [1, 1]], "mode": "walking"]])
        let moved = AnnotationNodes.translate(route, from: [0, 0], to: [1, 2])
        #expect(moved.positions == [[1, 2], [2, 3]])
        #expect(moved.routedGeometry == [[1, 2], [1.5, 2.2], [2, 3]])
        #expect(moved.routedMode == "walking")
    }
}

/// The web's `canvas-draw-style.test.ts`.
struct CanvasDrawStyleTests {
    @Test func eachToolHasItsOwnRows() {
        #expect(CanvasDrawStyle.options(.erase).isEmpty)
        #expect(CanvasDrawStyle.has(.line, .strokeCap))
        #expect(!CanvasDrawStyle.has(.polygon, .strokeCap))
        #expect(CanvasDrawStyle.has(.circle, .fillOpacity))
    }

    @Test func adoptingReplacesTheToolsStyle() {
        let styles: [AnnotationTool: DrawStyle] = [.line: ["strokeWidth": .number(9), "strokeStyle": "dotted"]]
        let line = annotation(.line, [[0, 0], [1, 1]], ["color": "coral", "strokeStyle": "dashed", "fillOpacity": .number(0.4)])
        let adopted = CanvasDrawStyle.adopt(styles, line)[.line]
        #expect(adopted == ["color": "coral", "strokeStyle": "dashed"])
    }

    @Test func percentLabels() {
        #expect(CanvasDrawStyle.percentLabel(0.35) == "35%")
    }
}

/// The web's `useCanvasHistory.test.ts`.
struct CanvasHistoryTests {
    private func history() -> CanvasHistory<Int> { CanvasHistory(0, unchanged: ==) }

    @Test func editsInsideTheIdleWindowAreOneStep() {
        var history = history()
        history.record(1, at: 10)
        history.record(2, at: 10.1)
        history.record(3, at: 10.2)
        #expect(history.undo() == 0)
        #expect(!history.canUndo)
    }

    @Test func deliberateEditsAreSeparateSteps() {
        var history = history()
        history.record(1, at: 10)
        history.record(2, at: 11)
        #expect(history.undo() == 1)
        #expect(history.undo() == 0)
        #expect(history.redo() == 1)
        #expect(history.redo() == 2)
    }

    @Test func anUnchangedSnapshotRecordsNothing() {
        var history = history()
        history.record(0, at: 10)
        #expect(!history.canUndo)
    }

    @Test func aNewEditDropsTheRedos() {
        var history = history()
        history.record(1, at: 10)
        _ = history.undo()
        history.record(5, at: 20)
        #expect(!history.canRedo)
    }

    @Test func aCheckpointClosesTheStep() {
        var history = history()
        history.record(1, at: 10)
        history.checkpoint()
        history.record(2, at: 10.1)
        #expect(history.undo() == 1)
    }

    @Test func keepsAtMostTheLimit() {
        var history = history()
        for step in 1...150 { history.record(step, at: Double(step)) }
        var count = 0
        while history.undo() != nil { count += 1 }
        #expect(count == CanvasHistory<Int>.limit)
    }
}

/// `route-path.ts`'s `pathFromTrip`, as far as a snapped canvas route keeps it.
struct SnappedPathTests {
    @Test func joinsLeafLegsWithoutRepeatingTheirSharedEnd() {
        let trip: JSONValue = ["segments": [
            ["geometry": [["lat": 0, "lng": 0], ["lat": 1, "lng": 1]], "distance": 10, "duration": 5],
            ["details": ["multimodalSegments": [["geometry": [["lat": 1, "lng": 1], ["lat": 2, "lng": 2]], "distance": 20, "duration": 7]]]],
        ]]
        let path = SnappedPath(trip: trip)
        #expect(path?.geometry == [[0, 0], [1, 1], [2, 2]])
        #expect(path?.distance == 30)
        #expect(SnappedPath.backendMode("cycling") == "biking")
    }
}
