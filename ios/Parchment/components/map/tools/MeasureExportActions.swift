import ParchmentKit
import SwiftUI

/// `MeasureExportActions.vue`: the open tool's result saved as a new canvas, or written to a file for the share sheet.
struct MeasureExportActions: View {
    @Environment(Router.self) private var router
    @State private var saving = false
    @State private var exported: ExportFile?
    @Environment(MapToolsStore.self) private var store

    private struct ExportFile: Identifiable {
        let url: URL
        var id: String { url.absoluteString }
    }

    var body: some View {
        let marks = annotations
        if !marks.isEmpty {
            HStack(spacing: 10) {
                Button { save(marks) } label: {
                    Label("measure.saveToCanvas", systemImage: "square.3.layers.3d").frame(maxWidth: .infinity)
                        .opacity(saving ? 0 : 1)
                        .overlay { if saving { ProgressView() } }
                }
                .buttonStyle(.borderedProminent)
                .disabled(saving)
                Menu {
                    Section("geoFile.export") {
                        ForEach(CanvasGeo.Format.allCases, id: \.self) { format in
                            Button(t("geoFile.formats.\(format.rawValue)")) { export(marks, format) }
                        }
                    }
                } label: {
                    Label("geoFile.export", systemImage: "square.and.arrow.up").labelStyle(.iconOnly).padding(.horizontal, 6)
                }
                .buttonStyle(.bordered)
                .accessibilityLabel(Text("geoFile.export"))
            }
            .controlSize(.large)
            .sheet(item: $exported) { ActivityView(url: $0.url, title: name).presentationDetents([.medium, .large]) }
        }
    }

    private var name: String {
        switch store.activeTool {
        case .radius: String(localized: "measure.circle")
        case .isochrone: String(localized: "isochrone.title")
        default: String(localized: "measure.title")
        }
    }

    private var annotations: [CanvasAnnotation] {
        switch store.activeTool {
        case .measure: [MeasurementAnnotations.measure(store.effectiveMeasurePoints, closed: store.isMeasureClosed)].compactMap { $0 }
        case .radius: [MeasurementAnnotations.radius(store.radiusCenter, meters: store.radiusMeters)].compactMap { $0 }
        case .isochrone:
            MeasurementAnnotations.isochrone(store.isochrone.origin, bands: store.isochrone.bands, mode: store.isochrone.mode.rawValue) {
                t("isochrone.minutes", ["count": $0], count: $0)
            }
        case .none: []
        }
    }

    private func save(_ marks: [CanvasAnnotation]) {
        saving = true
        var body = CanvasBody.empty
        for mark in marks { body = body.adding(mark, in: nil) }
        Task {
            defer { saving = false }
            do {
                let canvas = try await CanvasesStore.shared.create(CanvasMetadata(name: name), scheme: .serverKey, body: body.json)
                store.close()
                router.push(.canvasEditor(id: canvas.id))
            } catch {
                BannerStore.shared.error(String(localized: "canvases.saveFailed"))
            }
        }
    }

    private func export(_ marks: [CanvasAnnotation], _ format: CanvasGeo.Format) {
        var body = CanvasBody.empty
        body.annotations = marks
        exported = (try? CanvasGeo.file(CanvasGeo.collection(body, color: { ThemeColor.hex($0) }), format: format, name: name)).map(ExportFile.init)
    }
}
