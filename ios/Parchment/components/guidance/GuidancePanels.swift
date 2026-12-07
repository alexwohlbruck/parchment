import SwiftUI

/// Which panel guidance's sheet shows and how far it's pulled up, so the map's cards can open one.
@Observable
final class GuidancePanels {
    enum Panel: String { case steps, routes, search, parking, docks, destination }

    var path: [Panel] = []
    var detent = PresentationDetent.height(GuidanceSheet.peek)

    var isPeeking: Bool { detent == .height(GuidanceSheet.peek) }

    func open(_ panel: Panel) {
        path = [panel]
        detent = .medium
    }

    func close() {
        path = []
        detent = .height(GuidanceSheet.peek)
    }
}
