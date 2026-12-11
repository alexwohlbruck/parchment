import SwiftUI

extension View {
    /// Reveals disclosed rows inside their own row: the height grows from the top and the rows fade in, clipped to it,
    /// so nothing slides over the rows or headers around it. Animate the change with `withAnimation(.disclosure)`.
    func disclosureReveal(_ isExpanded: Bool) -> some View {
        fixedSize(horizontal: false, vertical: true)
            .frame(height: isExpanded ? nil : 0, alignment: .top)
            .clipped()
            .opacity(isExpanded ? 1 : 0)
            .accessibilityHidden(!isExpanded)
            .allowsHitTesting(isExpanded)
    }
}

extension Animation {
    /// The system spring for a disclosure; none with Reduce Motion, where the rows simply appear.
    static func disclosure(reduceMotion: Bool) -> Animation? {
        reduceMotion ? nil : .smooth
    }
}
