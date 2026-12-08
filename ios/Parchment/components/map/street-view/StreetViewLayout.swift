import SwiftUI

/// `StreetViewPip.vue` and `Map.vue`'s teleports: while street view is open, the imagery and the one map share the
/// screen, one large and one in a 16:9 inset at the top, and Swap exchanges them. The map is resized, never copied.
struct StreetViewLayout<Map: View>: View {
    @ViewBuilder var map: Map

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    private let store = StreetViewStore.shared

    private static var inset: CGFloat { 8 }
    private static var corner: CGFloat { 16 }

    var body: some View {
        GeometryReader { geo in
            let open = store.isOpen
            let full = CGRect(x: 0, y: 0, width: geo.size.width + geo.safeAreaInsets.leading + geo.safeAreaInsets.trailing,
                              height: geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom)
            let small = CGRect(x: Self.inset, y: geo.safeAreaInsets.top + Self.inset, width: full.width - Self.inset * 2,
                               height: (full.width - Self.inset * 2) * 9 / 16)
            let mapRect = open && !store.mapLarge ? small : full
            let imageryRect = store.mapLarge ? small : full
            ZStack(alignment: .topLeading) {
                if open {
                    Color.black
                    StreetViewImagery(large: !store.mapLarge)
                        .frame(width: imageryRect.width, height: imageryRect.height)
                        .clipShape(.rect(cornerRadius: store.mapLarge ? Self.corner : 0, style: .continuous))
                        .shadow(color: .black.opacity(store.mapLarge ? 0.25 : 0), radius: 10, y: 4)
                        .offset(x: imageryRect.minX, y: imageryRect.minY)
                        .zIndex(store.mapLarge ? 2 : 1)
                        .transition(reduceMotion ? .opacity : .scale(scale: 0.92).combined(with: .opacity))
                }
                map
                    .frame(width: mapRect.width, height: mapRect.height)
                    .clipShape(.rect(cornerRadius: open && !store.mapLarge ? Self.corner : 0, style: .continuous))
                    .shadow(color: .black.opacity(open && !store.mapLarge ? 0.25 : 0), radius: 10, y: 4)
                    .offset(x: mapRect.minX, y: mapRect.minY)
                    .zIndex(open && !store.mapLarge ? 2 : 0)
                if open {
                    StreetViewChrome(inset: small, safeBottom: geo.safeAreaInsets.bottom)
                        .frame(width: full.width, height: full.height, alignment: .topLeading)
                        .zIndex(3)
                        .transition(.opacity)
                }
            }
            .frame(width: full.width, height: full.height, alignment: .topLeading)
            .ignoresSafeArea()
            .animation(reduceMotion ? .easeInOut(duration: 0.2) : .smooth, value: open)
            .animation(.smooth, value: store.mapLarge)
        }
        .onChange(of: store.isOpen, initial: true) { _, open in
            if open { store.entered() } else { store.left() }
        }
    }
}
