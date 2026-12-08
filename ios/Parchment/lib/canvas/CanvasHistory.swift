import Foundation

/// `useCanvasHistory`: one undo stack of whole-editor snapshots. A step closes 250 ms after the last change, so a
/// drag is one step and two taps are two; snapshots are compared by the caller's cheap `unchanged`, never deeply.
nonisolated struct CanvasHistory<Snapshot> {
    static var idle: TimeInterval { 0.25 }
    static var limit: Int { 100 }

    private(set) var past: [Snapshot] = []
    private(set) var future: [Snapshot] = []
    private(set) var current: Snapshot
    private var lastChangeAt: TimeInterval = 0
    private let unchanged: (Snapshot, Snapshot) -> Bool

    init(_ initial: Snapshot, unchanged: @escaping (Snapshot, Snapshot) -> Bool) {
        current = initial
        self.unchanged = unchanged
    }

    var canUndo: Bool { !past.isEmpty }
    var canRedo: Bool { !future.isEmpty }

    /// Takes in the state after an edit; inside the idle window it joins the open step.
    mutating func record(_ next: Snapshot, at now: TimeInterval) {
        guard !unchanged(next, current) else { return }
        if past.isEmpty || now - lastChangeAt >= Self.idle {
            past = Array((past + [current]).suffix(Self.limit))
        }
        lastChangeAt = now
        current = next
        future = []
    }

    /// Closes the open step, so the next edit starts a new one.
    mutating func checkpoint() { lastChangeAt = 0 }

    mutating func undo() -> Snapshot? {
        guard let previous = past.popLast() else { return nil }
        future.append(current)
        current = previous
        lastChangeAt = 0
        return previous
    }

    mutating func redo() -> Snapshot? {
        guard let next = future.popLast() else { return nil }
        past.append(current)
        current = next
        lastChangeAt = 0
        return next
    }

    mutating func reset(_ snapshot: Snapshot) {
        past = []
        future = []
        current = snapshot
        lastChangeAt = 0
    }
}
