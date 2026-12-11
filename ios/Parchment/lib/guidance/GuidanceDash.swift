import CoreGraphics

/// The wide layout's guidance dash (`GuidanceDashLayout.vue`): a leading column with the banner on top and the
/// guidance sheet under it, the map beside it.
nonisolated enum GuidanceDash {
    /// The column's inset from the safe area's leading and top edges, and the card's from the bottom.
    static let inset: CGFloat = 16
    static let maxColumnWidth: CGFloat = 416
    static let columnShare: CGFloat = 0.44
    static let roomyHeight: CGFloat = 600
    /// The open sheet stops this far short of the banner.
    static let sheetTopGap: CGFloat = 20
    static let minExpandedHeight: CGFloat = 160
    /// A panel that marks places on the map leaves the rest of the window for them.
    static let mapPanelShare: CGFloat = 0.6

    /// `w-[min(26rem,44vw)]`, measured from the window's leading edge; the content sits inside its leading inset.
    static func columnWidth(window: CGFloat) -> CGFloat {
        min(maxColumnWidth, window * columnShare)
    }

    static func contentWidth(window: CGFloat, safeLeading: CGFloat) -> CGFloat {
        max(0, columnWidth(window: window) - safeLeading - inset)
    }

    /// Tall enough for the larger, arm's-length sizes of the banner, speed panel and map buttons.
    static func isRoomy(height: CGFloat) -> Bool {
        height >= roomyHeight
    }

    /// The sheet's open height: from its foot up to just under the banner.
    static func expandedHeight(window: CGFloat, ceiling: CGFloat, safeBottom: CGFloat, mapPanel: Bool) -> CGFloat {
        let below = window - ceiling - sheetTopGap - safeBottom - inset
        let room = mapPanel ? min(below, window * mapPanelShare) : below
        return max(minExpandedHeight, room)
    }
}
