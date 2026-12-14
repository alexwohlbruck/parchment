import ParchmentKit
import SwiftUI

/// `StreetView.vue`: the panorama with its loading and failure states, read by VoiceOver as one adjustable view.
struct StreetViewImagery: View {
    /// The imagery is the large view, so it reports the field of view the map's cone draws.
    var large: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(StreetViewStore.self) private var store

    var body: some View {
        ZStack {
            PanoramaView(image: store.panorama, angles: store.angles, aim: store.aim, onLook: store.looked, reduceMotion: reduceMotion,
                         onTap: { store.tapped(heading: $0, pitch: $1) },
                         onFieldOfView: { if large { store.fieldOfView = $0 } })
                .accessibilityElement()
                .accessibilityLabel(t("streetView.facing", ["heading": headingWord(store.facing)]))
                .accessibilityAdjustableAction { direction in
                    var turned = store.angles
                    turned.heading += direction == .increment ? 45 : -45
                    store.turn(to: turned)
                }
                .accessibilityActions {
                    ForEach(store.moveSectors, id: \.self) { point in
                        Button(t("streetView.move", ["heading": headingWord(point)])) {
                            store.move(towards: point)
                        }
                    }
                }
            if store.phase == .loading { Color.black.opacity(0.3).allowsHitTesting(false) }
            if store.phase == .loading || store.isBusy {
                ProgressView().tint(.white).controlSize(large ? .large : .regular)
            }
            if store.phase == .unavailable {
                ContentUnavailableView("streetView.unavailable.title", systemImage: "binoculars",
                                       description: Text("streetView.unavailable.description"))
                    .foregroundStyle(.white)
            }
            if store.phase == .offline {
                ContentUnavailableView {
                    Label("offline.emptyState.title", systemImage: "wifi.slash")
                } description: {
                    Text("offline.emptyState.description")
                } actions: {
                    Button("offline.retry") { Task { await store.retry() } }.actionButton().environment(\.colorScheme, .dark)
                }
                .foregroundStyle(.white)
            }
        }
        .background(.black)
        .task(id: StreetViewStore.LoadKey(imageId: store.routeImageId, token: store.token)) {
            await store.loadRouteImage()
        }
    }

    private func headingWord(_ point: Cardinal) -> String {
        t("guidance.voice.headings.\(point.rawValue)")
    }
}
