import SwiftUI

/// A plain bar button in the label colour (HIG): only a sheet's confirming action takes the accent, which its
/// `.confirmationAction` placement fills in.
struct BarItem<Content: View>: ToolbarContent {
    var placement: ToolbarItemPlacement = .automatic
    @ViewBuilder var content: Content

    var body: some ToolbarContent {
        ToolbarItemGroup(placement: placement) { content.tint(.primary) }
    }
}
