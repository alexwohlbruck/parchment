import SwiftUI

extension View {
    /// Reports a foldable's hinge, and the regions the system draws over, such as iPhone Duo's status region.
    func readsReservedRegions(hinge: Binding<Hinge>, occlusions: Binding<[CGRect]>) -> some View {
        modifier(ReservedRegionsReader(hinge: hinge, occlusions: occlusions))
    }
}

private struct ReservedRegionsReader: ViewModifier {
    @Binding var hinge: Hinge
    @Binding var occlusions: [CGRect]

    func body(content: Content) -> some View {
        // These APIs arrive with the iOS 27.1 SDK (Swift 6.4); Catalyst and older toolchains read none.
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.1, *) {
            content
                .onGeometryChange(for: CGRect?.self) { proxy in
                    proxy.reservedRegions(kind: .division).first(where: \.isActive)?.frame
                } action: { hinge.division = $0 }
                .onGeometryChange(for: [CGRect].self) { proxy in
                    proxy.reservedRegions(kind: .occlusion).filter(\.isActive).map(\.frame)
                } action: { occlusions = $0 }
                .onHingeChange { _, context in hinge.pose = context.hinge.flatMap { Hinge.Pose($0.status) } }
        } else {
            content
        }
        #else
        content
        #endif
    }
}

#if compiler(>=6.4) && !targetEnvironment(macCatalyst)
@available(iOS 27.1, *)
private extension Hinge.Pose {
    init?(_ status: DeviceHinge.Status) {
        switch status {
        case .closed: self = .closed
        case .partiallyOpen: self = .partiallyOpen
        case .fullyOpen: self = .open
        default: return nil
        }
    }
}
#endif
