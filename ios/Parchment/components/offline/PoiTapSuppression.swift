import SwiftUI

/// `useMapPoiClickSuppression`: taps on the map open nothing while the view shows. Pushing one suppressing view
/// over another keeps the taps claimed by whichever appeared last.
private struct PoiTapSuppression: ViewModifier {
    @Environment(MapStore.self) private var map
    @MainActor private static var owner: UUID?
    @State private var token = UUID()

    func body(content: Content) -> some View {
        content
            .onAppear {
                Self.owner = token
                map.onMapTap = { _, _ in }
            }
            .onDisappear {
                guard Self.owner == token else { return }
                Self.owner = nil
                map.onMapTap = nil
            }
    }
}

extension View {
    func suppressesPoiTaps() -> some View { modifier(PoiTapSuppression()) }
}
