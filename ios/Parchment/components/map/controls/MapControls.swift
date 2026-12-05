import SwiftUI

/// The floating controls over the map, laid out like the web's right-hand column.
struct MapControls: View {
    var body: some View {
        GlassEffectContainer {
            VStack(alignment: .trailing) {
                CompassControl()
                Spacer()
                LocateControl()
            }
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, MobileNavigation.peekHeight)
        .animation(.smooth, value: MapStore.shared.isRotated)
    }
}
