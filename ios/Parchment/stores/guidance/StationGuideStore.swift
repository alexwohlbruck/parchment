import Foundation
import Observation
import ParchmentKit

/// The station walk shown one step at a time where GPS can't follow (`updateStationGuide` in `guidance.store.ts`):
/// advanced by the pedometer and, on climbs, the barometer, or by Next.
@Observable
final class StationGuideStore {
    struct Shown: Equatable {
        var target: StationGuideTarget
        var state: StationProgress
    }

    private(set) var shown: Shown?

    @ObservationIgnored private var finished: Set<String> = []
    @ObservationIgnored private var stepsTo: Double?
    /// Says a newly reached step aloud.
    @ObservationIgnored var onStep: ((String) -> Void)?

    /// The current step's words, with the platform section on the closing walk.
    var text: String? {
        shown.map { StationGuidance.stepText($0.target.walk.steps, $0.state.step, spot: $0.target.spot) }
    }

    func update(_ segments: [StationGuidance.Segment], stage: TransitStage?, current: (index: Int, into: Double)?,
                engine: GuidanceEngine, nowMs: Double) {
        guard let target = StationGuide.target(segments, stage: stage, current: current), !finished.contains(target.key) else {
            shown = nil
            return
        }
        let ongoing = shown?.target.key == target.key ? shown?.state : nil
        if ongoing == nil { stepsTo = nil }
        let state = StationProgressTracker.update(ongoing ?? StationProgressTracker.start(target, nowMs: nowMs), target,
                                                  reading: reading(engine, nowMs: nowMs))
        show(target, state)
    }

    /// The rider has done the step shown.
    func next(nowMs: Double) {
        guard let shown else { return }
        if let state = StationProgressTracker.advance(shown.state, shown.target, nowMs: nowMs) {
            show(shown.target, state)
        } else {
            finished.insert(shown.target.key)
            self.shown = nil
        }
    }

    func reset() {
        shown = nil
        finished = []
        stepsTo = nil
    }

    private func reading(_ engine: GuidanceEngine, nowMs: Double) -> StationReading {
        let t = Date().timeIntervalSince1970
        let from = stepsTo ?? t
        stepsTo = t
        return StationProgressTracker.sensedReading(StationSensors(engine.diagnostics), t: t, nowMs: nowMs,
                                                    steps: { engine.stepsBetween(from, t) }, defaultStride: Pedometer.defaultStride)
    }

    private func show(_ target: StationGuideTarget, _ state: StationProgress) {
        let fresh = shown?.target.key != target.key || shown?.state.step != state.step
        shown = Shown(target: target, state: state)
        if fresh, let text { onStep?(text) }
    }
}
