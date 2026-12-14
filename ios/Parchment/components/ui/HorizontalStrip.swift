import SwiftUI

extension View {
    /// A horizontal scroll strip (`docs/native/design/strips.md`): it bleeds to its container's edges but stops at the
    /// side safe area, so on iPhone Duo nothing rests under the vertical bar. Its first item rests on the content
    /// margin, and its last scrolls fully into view. The partly visible last item is the only cue that there's more:
    /// no fades, masks or blurs.
    func horizontalStrip(margin: CGFloat = 16) -> some View {
        scrollIndicators(.never)
            .contentMargins(.horizontal, margin, for: .scrollContent)
            .scrollClipDisabled()
            .clipShape(HorizontalClip())
    }
}

/// Clips only the sides, so a strip's glass and shadows can spill above and below it but no item shows past its ends.
private nonisolated struct HorizontalClip: Shape {
    func path(in rect: CGRect) -> Path {
        Path(rect.insetBy(dx: 0, dy: -rect.height))
    }
}
