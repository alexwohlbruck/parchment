import SwiftUI

extension EnvironmentValues {
    /// Read once at the root from the size class; views never measure the window themselves (24b).
    @Entry var layoutMode: LayoutMode = .phone
    /// Under 340 wide: one column of tiles, and only street view, layers and locate on the map (24d).
    @Entry var isNarrowWindow = false
}
