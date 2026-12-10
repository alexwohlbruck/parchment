import CoreGraphics
import Testing
@testable import Parchment

struct WideLayoutTests {
    @Test func regularWidthIsWide() {
        #expect(LayoutMode(regularWidth: true) == .wide)
        #expect(LayoutMode(regularWidth: false) == .phone)
    }

    @Test(arguments: [(1376.0, 420.0), (1032.0, 330.0), (694.0, 320.0), (500.0, 320.0)])
    func panelWidthIsAThirdClampedTo320Through420(_ window: CGFloat, _ width: CGFloat) {
        #expect(SidebarPanelMetrics.width(window: window) == width)
    }

    @Test func mapPaddingClearsThePanelAndDropsToZeroWhenHidden() {
        #expect(SidebarPanelMetrics.mapLeadingPadding(window: 1376, hidden: false) == 444)
        #expect(SidebarPanelMetrics.mapLeadingPadding(window: 1376, safeLeading: 20, hidden: false) == 464)
        #expect(SidebarPanelMetrics.mapLeadingPadding(window: 1376, hidden: true) == 0)
    }

    @Test func zoomButtonsDefaultToTheLayoutUntilChosen() {
        #expect(LayoutMode.wide.zoomControlShown(chosen: nil))
        #expect(!LayoutMode.phone.zoomControlShown(chosen: nil))
        #expect(LayoutMode.phone.zoomControlShown(chosen: true))
        #expect(!LayoutMode.wide.zoomControlShown(chosen: false))
    }

    @Test func peekMapsToCollapsedAndTheRestToExpanded() {
        #expect(SidebarPanelMetrics.Height(phonePeek: true) == .collapsed)
        #expect(SidebarPanelMetrics.Height(phonePeek: false) == .expanded)
        #expect(SidebarPanelMetrics.Height.collapsed.toggled == .expanded)
    }
}
