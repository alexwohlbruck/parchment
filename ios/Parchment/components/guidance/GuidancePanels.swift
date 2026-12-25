import SwiftUI

/// Which panel guidance's sheet shows and how far it's pulled up, so the map's cards can open one.
@Observable
final class GuidancePanels {
    enum Panel: String { case steps, routes, search, parking, docks, destination }

    /// The floating sheet's grabber and even margins around the summary, measured on iOS 26.
    static let peekChrome: CGFloat = 25
    /// The dash card's list margins above and below the summary, measured on iOS 26.
    static let dashPeekChrome: CGFloat = 24

    var path: [Panel] = []
    /// The sheet's peek height, fitted to whichever summary it shows.
    private(set) var peek: CGFloat = 120
    /// The dash card's peek height, fitted to the same summary.
    private(set) var dashPeek: CGFloat = 120
    private(set) var isPeeking = true

    /// The sheet's selected height. Derived from `isPeeking`, so refitting the peek moves the sheet without
    /// changing which height is selected.
    var detent: PresentationDetent {
        get { isPeeking ? .height(peek) : .medium }
        set { isPeeking = newValue != .medium }
    }

    func open(_ panel: Panel) {
        path = [panel]
        isPeeking = false
    }

    func close() {
        path = []
        isPeeking = true
    }

    func fitPeek(summaryHeight: CGFloat) {
        guard summaryHeight > 0 else { return }
        let fitted = (summaryHeight + Self.peekChrome).rounded()
        if fitted != peek { peek = fitted }
        let dashFitted = (summaryHeight + Self.dashPeekChrome).rounded()
        if dashFitted != dashPeek { dashPeek = dashFitted }
    }
}
