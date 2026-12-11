import Foundation
import ParchmentKit

/// The web's `lib/measure/measure-click.ts`: where a tap on a measurement lands.
nonisolated enum MeasureClick {
    /// Inserted into a segment, closing the loop, or appended; nil for a closed path tapped off its edges.
    static func nextPoints(_ points: [Coordinates], _ click: Measure.Click, project: Measure.Project, isClosed: Bool,
                           thresholds: Measure.Thresholds = .pointer) -> [Coordinates]? {
        guard project(click.coordinate) != nil else { return points + [click.coordinate] }

        if let insert = Measure.segmentToInsert(points, click, project: project, threshold: thresholds.insert),
           let at = project(insert.point) {
            let ends = [points[insert.index], points[insert.index + 1]].compactMap(project)
            if !ends.contains(where: { Measure.distance(at, $0) < thresholds.vertex }) {
                var next = points
                next.insert(insert.point, at: insert.index + 1)
                return next
            }
        }

        if isClosed { return nil }
        if Measure.shouldCloseLoop(points, click, project: project, threshold: thresholds.close) {
            return points + [points[0]]
        }
        return points + [click.coordinate]
    }

    enum Action: Equatable {
        case add([Coordinates])
        case close([Coordinates])
        case open([Coordinates])
        case none

        var next: [Coordinates]? {
            switch self {
            case .add(let p), .close(let p), .open(let p): p
            case .none: nil
            }
        }
    }

    /// What placing at the crosshair would do, so the button can say it before it's pressed.
    static func crosshairAction(_ points: [Coordinates], at click: Measure.Click, project: Measure.Project,
                                thresholds: Measure.Thresholds = .pointer) -> Action {
        let closed = Measure.isClosed(points)
        if closed, Measure.shouldCloseLoop(points, click, project: project, threshold: thresholds.close) {
            return .open(Array(points.dropLast()))
        }
        guard let next = nextPoints(points, click, project: project, isClosed: closed, thresholds: thresholds) else { return .none }
        return !closed && Measure.isClosed(next) ? .close(next) : .add(next)
    }
}
