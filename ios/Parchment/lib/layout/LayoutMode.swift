import CoreGraphics

/// Phone sheets or the wide layout's floating panel, from the window's horizontal size class (24b).
nonisolated enum LayoutMode: Sendable {
    case phone, wide

    init(regularWidth: Bool) {
        self = regularWidth ? .wide : .phone
    }

    /// The zoom buttons show on wide layouts until the user picks, as the web's desktop default.
    func zoomControlShown(chosen: Bool?) -> Bool {
        chosen ?? (self == .wide)
    }
}

/// The wide layout's floating leading panel: its width, insets and the map padding it leaves.
nonisolated enum SidebarPanelMetrics {
    static let inset: CGFloat = 12
    static let minWidth: CGFloat = 320
    static let maxWidth: CGFloat = 420
    static let widthFraction: CGFloat = 0.32

    static func width(window: CGFloat) -> CGFloat {
        min(max(minWidth, (window * widthFraction).rounded()), maxWidth)
    }

    /// The map's leading padding: the panel's trailing edge plus the inset, as the web's `mapLeftObstruction`.
    static func mapLeadingPadding(window: CGFloat, safeLeading: CGFloat = 0, hidden: Bool) -> CGFloat {
        hidden ? 0 : safeLeading + inset + width(window: window) + inset
    }

    enum Height: Sendable {
        case collapsed, expanded

        /// Phone detents map across the switch: peek to collapsed, half and full to expanded.
        init(phonePeek: Bool) {
            self = phonePeek ? .collapsed : .expanded
        }

        var toggled: Height { self == .collapsed ? .expanded : .collapsed }
    }
}
