import Foundation

/// Keep the matching line and its measures intact. A lane join can contain
/// multiple vertices on one measure, or a brief sideways jog between straights.
nonisolated enum DriveLine {
    static func decode(_ raw: JSONValue?) -> MeasuredLine? {
        guard let pairs = raw?["coordinates"]?.arrayValue, let values = raw?["measures"]?.arrayValue,
              pairs.count >= 2, pairs.count == values.count else { return nil }
        var points: [Coordinates] = [], measures: [Double] = []
        for (pair, value) in zip(pairs, values) {
            guard let xy = pair.arrayValue, xy.count >= 2, let x = xy[0].numberValue, let y = xy[1].numberValue,
                  abs(x) <= 180, abs(y) <= 90, let s = value.numberValue, s.isFinite, s >= (measures.last ?? 0) else { return nil }
            points.append(Coordinates(lat: y, lng: x))
            measures.append(s)
        }
        return MeasuredLine(points: points, cumulative: measures, length: measures.last ?? 0)
    }

    /// Replace the whole join in one pass, matching the road's tangent on
    /// each side. Moving vertices independently can introduce another kink.
    private struct Join {
        var start: Double
        var end: Double
        var a: Coordinates
        var first: Coordinates
        var last: Coordinates
        var b: Coordinates

        func point(_ s: Double) -> Coordinates {
            let t = (s - start) / (end - start)
            let u = 1 - t
            let v0 = u * u * u, v1 = 3 * u * u * t, v2 = 3 * t * t * u, v3 = t * t * t
            return Coordinates(lat: v0 * a.lat + v1 * first.lat + v2 * last.lat + v3 * b.lat,
                               lng: v0 * a.lng + v1 * first.lng + v2 * last.lng + v3 * b.lng)
        }
    }

    private static func join(_ line: MeasuredLine, _ leg: NavSegment, _ s: Double, forCue: Bool = false) -> Join? {
        guard leg.mode == "driving", s - leg.startDistance >= 18, leg.endDistance - s >= 18 else { return nil }
        let a = line.point(at: s - 12), b = line.point(at: s + 12)
        let length = Geodesy.distanceMeters(a, b)
        guard (19.0...25.0).contains(length), abs(a.lng - b.lng) < 180 else { return nil }
        let before = Geodesy.bearingDeg(line.point(at: s - 18), a)
        let after = Geodesy.bearingDeg(b, line.point(at: s + 18))
        let chord = Geodesy.bearingDeg(a, b)
        guard abs(Bearing.delta(before, after)) <= (forCue ? 9 : 15),
              abs(Bearing.delta(before, chord)) <= (forCue ? 12 : 15),
              abs(Bearing.delta(after, chord)) <= (forCue ? 12 : 15) else { return nil }
        let curve = Join(start: s - 12, end: s + 12, a: a,
                         first: Geodesy.offset(a, meters: length / 3, headingDeg: before),
                         last: Geodesy.offset(b, meters: length / 3, headingDeg: after + 180), b: b)
        var i = line.segmentIndex(at: curve.start), difference = 0.0
        while i < line.points.count && line.cumulative[i] <= curve.end {
            if line.cumulative[i] >= curve.start {
                difference = max(difference, Geodesy.distanceMeters(line.points[i], curve.point(line.cumulative[i])))
                if difference > 3.8 { return nil }
            }
            i += 1
        }
        if forCue {
            let at = line.point(at: s)
            let incoming = Geodesy.bearingDeg(line.point(at: s - 3), at)
            let outgoing = Geodesy.bearingDeg(at, line.point(at: s + 3))
            guard abs(Bearing.delta(incoming, outgoing)) >= 18 else { return nil }
        }
        return difference >= 0.12 ? curve : nil
    }

    static func smooth(_ line: MeasuredLine, _ segments: [NavSegment]) -> MeasuredLine {
        guard line.points.count > 2, segments.contains(where: { $0.mode == "driving" }) else { return line }
        var leg = 0, next = 0, end = -Double.infinity
        var result = MeasuredLine(points: [], cumulative: [], length: line.length)
        func appendOriginal(before limit: Double) {
            while next < line.points.count && line.cumulative[next] < limit {
                result.points.append(line.points[next])
                result.cumulative.append(line.cumulative[next])
                next += 1
            }
        }
        for i in 1..<(line.points.count - 1) {
            let s = line.cumulative[i]
            guard s - 12 > end else { continue }
            while leg + 1 < segments.count && s > segments[leg].endDistance { leg += 1 }
            let short = min(s - line.cumulative[i - 1], line.cumulative[i + 1] - s)
            guard short < 12, segments[leg].mode == "driving" else { continue }
            let before = Geodesy.bearingDeg(line.points[i - 1], line.points[i])
            let after = Geodesy.bearingDeg(line.points[i], line.points[i + 1])
            guard short < 0.15 || abs(Bearing.delta(before, after)) >= 20,
                  let curve = join(line, segments[leg], s) else { continue }
            appendOriginal(before: curve.start)
            for j in 0...12 {
                let at = j == 12 ? curve.end : curve.start + Double(j) * 2
                result.points.append(curve.point(at))
                result.cumulative.append(at)
            }
            end = curve.end
            while next < line.points.count && line.cumulative[next] <= end { next += 1 }
        }
        guard next > 0 else { return line }
        appendOriginal(before: .infinity)
        return result
    }

    /// Suppress a cue only with evidence on the original routing geometry.
    static func steps(_ steps: [NavStep], _ line: MeasuredLine, _ segments: [NavSegment]) -> [NavStep] {
        var result: [NavStep] = []
        for var step in steps {
            let cue = step.instruction
            if let previous = result.last, previous.segmentIndex == step.segmentIndex,
               (cue.streetName ?? cue.streetRef ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false,
               cue.streetName == previous.instruction.streetName,
               cue.streetRef == previous.instruction.streetRef, cue.roadClass == previous.instruction.roadClass,
               ["turn", "continue"].contains(cue.type),
               ["slight-left", "slight-right", "slight left", "slight right", "left", "right"].contains(cue.modifier ?? ""),
               cue.exitNumber == nil, cue.exitRef?.nilIfEmpty == nil, cue.destination?.nilIfEmpty == nil, step.lanePlan == nil,
               join(line, segments[step.segmentIndex], step.startDistance, forCue: true) != nil {
                let index = result.count - 1
                result[index].instruction.distance += cue.distance
                result[index].instruction.duration += cue.duration
            } else {
                step.index = result.count
                result.append(step)
            }
        }
        return result
    }
}
