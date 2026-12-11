import CoreGraphics
import Foundation
import Observation

/// Heights the content sheet's views measure for themselves, as the web's `useSheetPeek`.
@Observable
final class SheetStore {
    static var shared: SheetStore { WindowRegistry.shared.active.sheet }

    /// Each view's peek height, by route, for views whose `SheetMeta` measures it.
    var measuredPeek: [AppRoute: CGFloat] = [:]

    /// A view asking the content sheet to move to one of its own heights; `id` lets the same height be asked again.
    struct DetentRequest: Equatable {
        var point: SheetMeta.SnapPoint
        var id = UUID()
    }

    private(set) var contentDetentRequest: DetentRequest?

    /// Moves the content sheet, when the open route has that height (Ask's composer raising it to full).
    func requestContentDetent(_ point: SheetMeta.SnapPoint) {
        contentDetentRequest = DetentRequest(point: point)
    }
}
