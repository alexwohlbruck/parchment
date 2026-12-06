import CoreGraphics
import Observation

/// Heights the content sheet's views measure for themselves, as the web's `useSheetPeek`.
@Observable
final class SheetStore {
    static let shared = SheetStore()

    /// Each view's peek height, by route, for views whose `SheetMeta` measures it.
    var measuredPeek: [AppRoute: CGFloat] = [:]
}
