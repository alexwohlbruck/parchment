import SwiftUI

extension EnvironmentValues {
    /// Read once at the root from the size class; views never measure the window themselves (24b).
    @Entry var layoutMode: LayoutMode = .phone
}
