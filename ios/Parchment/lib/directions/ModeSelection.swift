import Foundation
import ParchmentKit

// The web's lib/directions/mode-selection.ts.

nonisolated enum ModeSelection {
    /// The modes a rider can pick on their own or in combination, in display order.
    static let pickableModes = [SelectedMode.walking, SelectedMode.biking, SelectedMode.transit, SelectedMode.driving]

    private static let tokens: [String: [String]] = [
        SelectedMode.walking: [],
        SelectedMode.biking: ["biking", "bikeshare"],
        SelectedMode.transit: ["transit"],
        SelectedMode.driving: ["driving"],
    ]

    /// The selection after tapping one mode: on if it was off, off if it was on. Empty means every mode.
    static func toggle(_ selection: [String], _ mode: String) -> [String] {
        let next = selection.contains(mode) ? selection.filter { $0 != mode } : selection + [mode]
        return pickableModes.filter { next.contains($0) }
    }

    /// One mode is planned as itself; several, or none, as every mode.
    static func plannedMode(_ selection: [String]) -> String {
        selection.count == 1 ? selection[0] : SelectedMode.multi
    }

    /// The standing exclusions minus the picked modes' tokens, plus every unpicked mode's tokens, for a mix of two or more.
    static func excluded(for selection: [String], standing: [String]) -> [String] {
        guard selection.count >= 2 else { return standing }
        let picked = Set(selection.flatMap { tokens[$0] ?? [] })
        let unpicked = pickableModes.filter { !selection.contains($0) }.flatMap { tokens[$0] ?? [] }
        var seen = Set<String>()
        return (standing.filter { !picked.contains($0) } + unpicked).filter { seen.insert($0).inserted }
    }

    /// Walking to and from a ride always fits; walking the whole way needs walking picked.
    static func fits(selection: [String], modes: [String]) -> Bool {
        if selection.count < 2 || selection.contains(SelectedMode.walking) { return true }
        return modes.contains { $0 != "walking" }
    }

    /// The modes picked, from the stored mode and mix: a mix of two or more wins, else the one mode, else none (all).
    static func selection(selectedMode: String, modeMix: [String]) -> [String] {
        if modeMix.count > 1 { return modeMix }
        return pickableModes.contains(selectedMode) ? [selectedMode] : []
    }
}
