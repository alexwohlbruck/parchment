import ParchmentKit
import SwiftUI

/// `StreetViewPip.vue` and `Map.vue`'s teleports: while street view is open, the imagery and the one map share the
/// screen, one large and one in a 16:9 inset at the top (`StreetViewFrames`), and Swap exchanges them. The map is
/// resized, never copied.
struct StreetViewLayout<Map: View>: View {
    @ViewBuilder var map: Map

    /// The map has moved into the inset; it waits there for the imagery to grow out of the peek first.
    @State private var mapInset = false
    /// The map fades rather than resizes into and out of the inset around the peek's grow and shrink.
    @State private var mapHidden = false
    @State private var regions = ReservedRegions()
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.sidebarCover) private var sidebarCover
    @Environment(StreetViewStore.self) private var store

    private static var corner: CGFloat { 16 }
    private static var peekCorner: CGFloat { 12 }

    var body: some View {
        GeometryReader { geo in
            let open = store.isOpen
            let full = CGRect(x: 0, y: 0, width: geo.size.width + geo.safeAreaInsets.leading + geo.safeAreaInsets.trailing,
                              height: geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom)
            let frames = frames(geo, size: full.size)
            let small = frames.inset
            let mapSmall = mapInset && !store.mapLarge
            let mapRect = mapSmall ? small : full
            let peek = store.atPeek ? store.peekOrigin : nil
            let imageryRect = peek?.frame ?? (store.mapLarge && mapInset ? small : full)
            let imageryCorner = peek != nil ? Self.peekCorner : (store.mapLarge && mapInset ? Self.corner : 0)
            ZStack(alignment: .topLeading) {
                if open {
                    Color.black.opacity(mapInset ? 1 : 0)
                    StreetViewImagery(large: !store.mapLarge)
                        .overlay { thumbnail }
                        .frame(width: imageryRect.width, height: imageryRect.height)
                        .clipShape(.rect(cornerRadius: imageryCorner, style: .continuous))
                        .shadow(color: .black.opacity(imageryCorner > 0 ? 0.25 : 0), radius: 10, y: 4)
                        .offset(x: imageryRect.minX, y: imageryRect.minY)
                        .zIndex(mapInset ? (store.mapLarge ? 2 : 1) : 3)
                        .transition(store.peekOrigin != nil ? .identity : reduceMotion ? .opacity : .scale(scale: 0.92).combined(with: .opacity))
                }
                map
                    .frame(width: mapRect.width, height: mapRect.height)
                    .opacity(mapHidden ? 0 : 1)
                    .clipShape(.rect(cornerRadius: mapSmall ? Self.corner : 0, style: .continuous))
                    .shadow(color: .black.opacity(mapSmall ? 0.25 : 0), radius: 10, y: 4)
                    .offset(x: mapRect.minX, y: mapRect.minY)
                    .zIndex(mapSmall ? 2 : 0)
                if open && mapInset && !store.closingToPeek {
                    StreetViewChrome(frames: frames)
                        .frame(width: full.width, height: full.height, alignment: .topLeading)
                        .zIndex(4)
                        .transition(.opacity)
                }
            }
            .frame(width: full.width, height: full.height, alignment: .topLeading)
            .ignoresSafeArea()
            .readsReservedRegions($regions)
            .animation(reduceMotion ? .easeInOut(duration: 0.2) : .smooth, value: store.isOpen)
            .animation(.smooth, value: store.mapLarge)
        }
        .onChange(of: store.isOpen, initial: true) { _, open in
            if open { entered() } else { left() }
        }
        .onChange(of: store.closingToPeek) { _, closing in
            if closing { shrinkToPeek() }
        }
        .onChange(of: store.isOpen && !store.mapLarge, initial: true) { _, light in
            BannerWindow.lightStatusBar = light
        }
    }

    private func frames(_ geo: GeometryProxy, size: CGSize) -> StreetViewFrames {
        let safe = geo.safeAreaInsets
        return StreetViewFrames(size: size, safe: (safe.top, max(safe.leading, sidebarCover), safe.bottom, safe.trailing),
                                compactWidth: sizeClass == .compact, division: regions.hinge.division(orCreaseIn: size),
                                occlusions: regions.occlusions, crease: regions.crease, foldable: deviceFolds)
    }

    /// The peek's thumbnail over the imagery while it grows, until the first texture is drawn.
    @ViewBuilder
    private var thumbnail: some View {
        if let origin = store.peekOrigin, store.atPeek || store.panorama == nil {
            AsyncImage(url: URL(string: origin.thumbUrl)) { image in
                image.resizable().scaledToFill()
            } placeholder: {
                Color.clear
            }
            .allowsHitTesting(false)
            .transition(.opacity.animation(.easeOut(duration: 0.25)))
        }
    }

    private func entered() {
        store.entered()
        guard store.atPeek else {
            withAnimation(reduceMotion ? .easeInOut(duration: 0.2) : .smooth) { mapInset = true }
            return
        }
        Task { @MainActor in
            withAnimation(.smooth(duration: 0.45)) {
                store.atPeek = false
            } completion: {
                instantly { mapHidden = true; mapInset = true }
                withAnimation(.easeOut(duration: 0.25)) { mapHidden = false }
            }
        }
    }

    private func left() {
        if store.atPeek {
            instantly { store.left() }
            return
        }
        withAnimation(reduceMotion ? .easeInOut(duration: 0.2) : .smooth) { mapInset = false }
        store.left()
    }

    /// Close from the peek: the map leaves the inset, the imagery shrinks into the peek, and only then does the route
    /// go back, so the place's return doesn't hitch the shrink.
    private func shrinkToPeek() {
        withAnimation(.easeIn(duration: 0.2)) {
            mapHidden = true
        } completion: {
            instantly { mapInset = false; mapHidden = false }
            withAnimation(.snappy(duration: 0.35)) {
                store.atPeek = true
            } completion: {
                instantly { store.finishClose() }
            }
        }
    }

    private func instantly(_ change: () -> Void) {
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction, change)
    }
}

private let deviceFolds = DeviceModel.foldables.contains(AppInfo.modelIdentifier)

/// A foldable's hinge, its crease even while it lies flat, and the regions the system draws over, such as iPhone Duo's
/// status region, in the reading view's own coordinates.
nonisolated private struct ReservedRegions: Equatable, Sendable {
    var hinge = Hinge()
    var crease: CGRect?
    var occlusions: [CGRect] = []
}

private extension View {
    @ViewBuilder
    func readsReservedRegions(_ regions: Binding<ReservedRegions>) -> some View {
        // These arrive with the iOS 27.1 SDK (Swift 6.4); Catalyst and older toolchains read none.
        #if compiler(>=6.4) && !targetEnvironment(macCatalyst)
        if #available(iOS 27.1, *) {
            onGeometryChange(for: [CGRect].self) { proxy in
                proxy.reservedRegions(kind: .division, options: .includeInactive).map(\.frame)
            } action: { divisions in
                regions.wrappedValue.crease = divisions.first
            }
            .onGeometryChange(for: CGRect?.self) { proxy in
                proxy.reservedRegions(kind: .division).first(where: \.isActive)?.frame
            } action: { regions.wrappedValue.hinge.division = $0 }
            .onGeometryChange(for: [CGRect].self) { proxy in
                proxy.reservedRegions(kind: .occlusion).filter(\.isActive).map(\.frame)
            } action: { regions.wrappedValue.occlusions = $0 }
            .onHingeChange { _, context in regions.wrappedValue.hinge.pose = context.hinge.flatMap { Hinge.Pose($0.status) } }
        } else {
            self
        }
        #else
        self
        #endif
    }
}
