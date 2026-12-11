import ParchmentKit
import SwiftUI

/// `/navigate/preview`, as `RoutePreview.vue`: a card at the bottom steps through the leg's turns with the camera flying
/// to each, or shows the whole route; Close goes back.
struct RoutePreviewView: View {
    let route: AppRoute

    private let preview = RoutePreviewStore.shared
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    private let app = AppStore.shared

    var body: some View {
        Color.clear
            .overlay(alignment: .top) {
                HStack {
                    Spacer()
                    Button("guidance.preview.close", systemImage: "xmark", role: .close) { close() }
                        .labelStyle(.iconOnly)
                        .buttonStyle(.glass)
                        .buttonBorderShape(.circle)
                        .controlSize(.large)
                }
                .padding(.horizontal, 16)
            }
            .overlay(alignment: .bottom) {
                card
                    .padding(.horizontal, 12)
                    .padding(.bottom, 8)
            }
            .onAppear {
                guard preview.route != nil else { return router.replace(with: .directions()) }
                frame()
                #if DEBUG
                for part in (LaunchOptions.expand ?? "").split(separator: ",") where part.hasPrefix("step:") {
                    preview.stepIndex = Int(part.dropFirst(5)).map { min($0, preview.steps.count - 1) }
                }
                #endif
            }
            .onDisappear {
                preview.close()
                map.engine?.showGuidancePuck(false)
            }
            .onChange(of: preview.stepIndex) { _, _ in frame() }
    }

    private var card: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let index = preview.stepIndex, preview.steps.indices.contains(index) {
                let step = preview.steps[index]
                HStack(alignment: .top, spacing: 14) {
                    ManeuverIconView(kind: step.instruction.kind, exit: step.instruction.exitNumber, size: 40)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: InstructionText.stepText(step.instruction)).font(.title3.weight(.semibold)).lineLimit(3)
                        if step.instruction.distance > 0 {
                            Text(verbatim: t("guidance.preview.for", ["distance": DistanceFormat.format(meters: step.instruction.distance, units: app.unitSystem)]))
                                .font(.subheadline).foregroundStyle(.secondary)
                        }
                    }
                    Spacer(minLength: 0)
                }
                StepStreetImage(point: step.instruction.coordinate)
            } else if let trip = preview.trip {
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: destination ?? t("guidance.preview.title")).font(.title3.weight(.semibold)).lineLimit(2)
                    HStack(spacing: 6) {
                        DurationText(seconds: legDuration(trip), valueFont: .subheadline.weight(.semibold), unitFont: .subheadline)
                        Text(verbatim: "· " + DistanceFormat.format(meters: preview.route?.length ?? 0, units: app.unitSystem))
                            .font(.subheadline)
                    }
                    .foregroundStyle(.secondary)
                }
            }
            HStack(spacing: 10) {
                Button("guidance.preview.overview") { preview.stepIndex = nil }
                    .buttonStyle(.bordered)
                    .disabled(preview.stepIndex == nil)
                Spacer()
                Text(verbatim: preview.stepIndex.map { t("guidance.preview.stepOf", ["n": $0 + 1, "total": preview.steps.count]) }
                    ?? t("guidance.preview.steps", ["n": preview.steps.count]))
                    .font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
                Button { preview.previous() } label: { Image(systemName: "chevron.left").frame(width: 20, height: 20) }
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.circle)
                    .disabled(preview.stepIndex == nil)
                    .accessibilityLabel(Text("guidance.preview.previous"))
                Button { preview.next() } label: { Image(systemName: "chevron.right").frame(width: 20, height: 20) }
                    .buttonStyle(.borderedProminent)
                    .buttonBorderShape(.circle)
                    .disabled(preview.stepIndex == preview.steps.count - 1)
                    .accessibilityLabel(Text("guidance.preview.next"))
            }
            .controlSize(.large)
        }
        .padding(20)
        .glassEffect(.regular, in: .rect(cornerRadius: 28, style: .continuous))
    }

    private var destination: String? {
        guard let trip = preview.trip else { return nil }
        return LegNavigation.segments(trip, legIndex: preview.legIndex).last.flatMap { ($0.end ?? $0.raw["end"])?["label"]?.stringValue }
    }

    private func legDuration(_ trip: TripOption) -> Double {
        LegNavigation.segments(trip, legIndex: preview.legIndex).reduce(0) { $0 + $1.duration }
    }

    /// Overview fits the route flat and north up; a step flies to it facing the turn.
    private func frame() {
        guard let route = preview.route else { return }
        let bottom: CGFloat = 200
        if let index = preview.stepIndex, preview.steps.indices.contains(index) {
            let target = PreviewCamera.focus(route, preview.steps[index])
            map.engine?.setGuidanceCamera(CameraFrame(center: target.center, zoom: target.zoom, pitch: target.pitch, bearing: target.bearing,
                                                      topInset: 0, nextFrameSec: 1),
                                          bottomInset: bottom, duration: PreviewCamera.flyDurationSec)
        } else if let bounds = PreviewCamera.overview(route) {
            map.engine?.fitGuidance(bounds, top: 80, bottom: bottom, pitch: 0, bearing: 0, duration: PreviewCamera.flyDurationSec)
        }
    }

    private func close() {
        router.back()
    }
}
