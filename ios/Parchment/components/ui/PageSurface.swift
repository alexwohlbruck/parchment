import SwiftUI

extension EnvironmentValues {
    /// What a page's pinned columns and headers fill with to mask content scrolling beneath them: the page's own
    /// opaque background, or clear where the page sits on the Mac sidebar's glass.
    @Entry var pageSurface = AnyShapeStyle(Color(.systemBackground))
    /// The same for grouped pages.
    @Entry var groupedPageSurface = AnyShapeStyle(Color(.systemGroupedBackground))
}
