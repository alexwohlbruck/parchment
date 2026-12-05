import SwiftUI

struct CompassControl: View {
    private let map = MapStore.shared

    var body: some View {
        if map.isRotated {
            MapControlButton(label: "Face north", systemImage: "location.north.line.fill") {
                map.resetNorth()
            }
            .rotationEffect(.degrees(-map.bearing))
            .transition(.scale.combined(with: .opacity))
        }
    }
}
