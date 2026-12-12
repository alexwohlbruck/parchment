import ParchmentKit
import SwiftUI

/// While guidance runs behind another screen (`GuidanceReturnBar.vue`): a glass capsule with the next turn, its
/// distance and road, or the status headline; tapping goes back to guidance. After the app was cut short mid-leg it
/// offers to continue instead, swiped away to discard. While the watch guides (31k), it says so, with *Continue here*.
struct GuidanceReturnBar: View {
    @Environment(WindowScope.self) private var scope
    private let store = GuidanceStore.shared
    @Environment(Router.self) private var router
    private let app = AppStore.shared
    @State private var resumable = GuidanceSnapshot.resumable()
    private let watch = WatchOwnershipStore.shared

    var body: some View {
        Group {
            if store.isActive {
                Button(action: returnToGuidance) { capsule(active) }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("guidance.resume"))
            } else if watch.showsBanner {
                watchGuiding
            } else if let resumable {
                Button { resume(resumable) } label: {
                    capsule(HStack(spacing: 12) {
                        Image(systemName: "location.north.fill").font(.title3)
                        Text(verbatim: t("guidance.background.resume", ["place": resumable.destination ?? t("guidance.arrival.destination")]))
                            .font(.headline).lineLimit(1)
                    })
                }
                .buttonStyle(.plain)
                .gesture(DragGesture(minimumDistance: 20).onEnded { value in
                    if abs(value.translation.width) > 60 || value.translation.height < -30 { discard() }
                })
            }
        }
        .padding(.horizontal, 12)
        .animation(.smooth, value: store.isActive)
    }

    private var active: some View {
        HStack(spacing: 12) {
            if let transit = store.transit, store.status == .navigating,
               let headline = TransitStageText.headline(transit, nowMs: Date.now.timeIntervalSince1970 * 1000) {
                let segment = store.transitInputs.indices.contains(transit.segmentIndex) ? store.transitInputs[transit.segmentIndex] : nil
                if let line = segment?.lineName?.nilIfEmpty {
                    RouteBullet(label: line, color: segment?.lineColor, textColor: segment?.lineTextColor, size: .md)
                }
                VStack(alignment: .leading, spacing: 0) {
                    Text(verbatim: headline).font(.headline).lineLimit(1)
                    if let detail = TransitStageText.detail(transit, segment: segment) {
                        Text(verbatim: detail).font(.subheadline).lineLimit(1).opacity(0.9)
                    }
                }
            } else if let next = store.summary?.next, store.status == .navigating, !store.isOffRoute {
                ManeuverIconView(kind: next.instruction.kind, exit: next.instruction.exitNumber, size: 30)
                VStack(alignment: .leading, spacing: 0) {
                    if let meters = store.summary?.distanceToNext {
                        Text(verbatim: GuidanceText.distance(GuidanceDisplay.bannerDistance(meters, metric: app.unitSystem == .metric)))
                            .font(.headline).monospacedDigit()
                    }
                    if let session = store.session, let road = GuidanceText.nextRoad(session.route, next, s: store.puck?.s ?? 0, rich: store.nextInstruction, destination: session.destination) {
                        Text(verbatim: road).font(.subheadline).lineLimit(1).opacity(0.9)
                    }
                }
            } else {
                Text(verbatim: GuidanceDisplay.bannerHeadline(store.status, offRoute: store.isOffRoute) ?? t("guidance.waitingForLocation"))
                    .font(.headline)
            }
        }
    }

    /// *Guiding on your watch* on glass, as Maps shows a trip on another device: *Continue here* is the one action, and the
    /// close button or a swipe up puts it away for this trip. Ending the trip is in its menu.
    private var watchGuiding: some View {
        HStack(spacing: 12) {
            Image(systemName: "applewatch")
                .font(.title2)
                .foregroundStyle(.tint)
                .frame(width: 32)
            Text(verbatim: t("watch.guidance.onWatch"))
                .font(.headline)
                .lineLimit(2)
            Spacer(minLength: 0)
            Button(t("watch.guidance.continueOnPhone"), action: watch.continueHere)
                .buttonStyle(.glassProminent)
                .fixedSize()
            Button(role: .close) { withAnimation(.smooth) { watch.dismissBanner() } }
                .buttonStyle(.glass)
                .labelStyle(.iconOnly)
                .tint(.primary)
        }
        .padding(.leading, 16)
        .padding(.trailing, 10)
        .padding(.vertical, 10)
        .glassEffect(.regular, in: .rect(cornerRadius: 28))
        .contextMenu {
            Button(t("guidance.exitShort"), systemImage: "xmark", role: .destructive, action: watch.end)
        }
        .gesture(DragGesture(minimumDistance: 20).onEnded { value in
            if value.translation.height < -30 { withAnimation(.smooth) { watch.dismissBanner() } }
        })
        .transition(.move(edge: .top).combined(with: .opacity))
    }

    private func capsule(_ content: some View) -> some View {
        HStack(spacing: 12) {
            content
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.subheadline.weight(.semibold)).opacity(0.8)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 18)
        .frame(height: 56)
        .background(ManeuverBanner.fill, in: .capsule)
        .glassEffect(.clear, in: .capsule)
        .contentShape(.capsule)
    }

    private func resume(_ snapshot: GuidanceSnapshot) {
        var trip = snapshot.trip
        trip.segments = trip.segments.filter { $0.legIndex != snapshot.legIndex } + snapshot.segments
        resumable = nil
        Task {
            if await GuidanceStarter.shared.start(trip: trip, legIndex: snapshot.legIndex) { router.push(.guidance) }
        }
    }

    /// Guidance running in another window is brought forward there rather than shown twice.
    private func returnToGuidance() {
        let windows = WindowRegistry.shared
        if windows.guidanceRunsElsewhere(than: scope, isGuiding: store.isActive), let owner = windows.guidanceOwner {
            owner.router.push(.guidance)
            windows.focus(owner)
        } else {
            router.push(.guidance)
        }
    }

    private func discard() {
        GuidanceSnapshot.clear()
        withAnimation(.smooth) { resumable = nil }
    }
}
