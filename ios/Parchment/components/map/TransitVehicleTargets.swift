import SwiftUI

/// VoiceOver targets over the map's vehicle badges, which as style symbols have no accessibility of their own: each
/// reads "Blue · train, Updated 3m ago" and picks the vehicle as a tap on its badge does.
struct TransitVehicleTargets: View {
    private static let size: CGFloat = 32
    var rotors: Namespace.ID

    static func vehicles(_ route: TransitRouteStore) -> [TransitVehiclePosition] {
        (route.vehicles ?? TripVehiclesStore.shared.drawing)?.vehicles ?? []
    }

    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
    @Environment(MapStore.self) private var map
    @Environment(TransitRouteStore.self) private var route

    var body: some View {
        if voiceOver, let drawing = route.vehicles ?? TripVehiclesStore.shared.drawing {
            SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
                ZStack(alignment: .topLeading) {
                    ForEach(drawing.vehicles, id: \.vehicleId) { vehicle in
                        if let point = map.engine?.screenPoint(of: vehicle.point) {
                            target(vehicle, selected: drawing.selected == vehicle.vehicleId, now: context.date)
                                .offset(x: point.x - Self.size / 2, y: point.y - Self.size / 2)
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
        }
    }

    private func target(_ vehicle: TransitVehiclePosition, selected: Bool, now: Date) -> some View {
        Color.clear
            .frame(width: Self.size, height: Self.size)
            .allowsHitTesting(false)
            .accessibilityElement()
            .accessibilityLabel(Text(verbatim: VehicleLabel.spoken(vehicle, now: now)))
            .accessibilityAddTraits(route.onVehicleTap == nil ? [] : selected ? [.isButton, .isSelected] : .isButton)
            .accessibilityAction { route.onVehicleTap?(vehicle.vehicleId) }
            .accessibilityRotorEntry(id: vehicle.vehicleId, in: rotors)
    }
}
