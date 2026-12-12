import SwiftUI

extension View {
    /// Reports a foldable's hinge: its pose, and the division region where it crosses this view.
    func readsHinge(_ hinge: Binding<Hinge>) -> some View {
        modifier(HingeReader(hinge: hinge))
    }
}

private struct HingeReader: ViewModifier {
    @Binding var hinge: Hinge

    func body(content: Content) -> some View {
        // The hinge APIs arrive with the iOS 27.1 SDK (Swift 6.4); Catalyst and older toolchains read no hinge.
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.1, *) {
            content
                .onGeometryChange(for: CGRect?.self) { proxy in
                    proxy.reservedRegions(kind: .division).first(where: \.isActive)?.frame
                } action: { hinge.division = $0 }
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
