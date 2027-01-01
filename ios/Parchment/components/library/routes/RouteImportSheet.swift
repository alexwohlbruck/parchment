import ParchmentKit
import SwiftUI
import UniformTypeIdentifiers

/// `RouteImportDialog.vue`: after a GPX or KML file is picked, whether to keep its track as drawn or redraw it along
/// roads, then the builder.
struct RouteImportSheet: View {
    let track: RouteImport.Track
    let onOpen: () -> Void

    @State private var followRoads = false
    @Environment(\.dismiss) private var dismiss

    static let types: [UTType] = [
        UTType(filenameExtension: "gpx") ?? .xml, UTType(filenameExtension: "kml") ?? .xml, UTType(importedAs: "com.google.earth.kmz"),
    ]

    var body: some View {
        NavigationStack {
            List {
                Section {
                    choice(false, "library.routeImport.keepTrack", "scribble.variable")
                    choice(true, "library.routeImport.followRoads", "point.topleft.down.to.point.bottomright.curvepath")
                } footer: {
                    Text("library.routeImport.description")
                }
                .platterRows()
            }
            .listStyle(.insetGrouped)
            .groupedList()
            .navigationTitle(Text(verbatim: t("library.routeImport.title", ["name": track.name])))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                CloseItem { dismiss() }
            }
            .safeAreaInset(edge: .bottom) {
                Button(action: open) { Text("library.routeImport.open").frame(maxWidth: .infinity) }
                    .actionButton(.primary)
                    .controlSize(.large)
                    .padding(.horizontal, 20)
                    .padding(.bottom, 8)
            }
        }
        .sheetDetents([.medium])
    }

    private func choice(_ value: Bool, _ key: LocalizedStringKey, _ symbol: String) -> some View {
        Button { followRoads = value } label: {
            HStack {
                Label(key, systemImage: symbol)
                Spacer()
                if followRoads == value { Image(systemName: "checkmark").foregroundStyle(.tint) }
            }
            .contentShape(.rect)
        }
        .foregroundStyle(.primary)
        .accessibilityAddTraits(followRoads == value ? .isSelected : [])
    }

    private func open() {
        RouteBuilderStore.shared.pendingImport = (track.name, RouteImport.waypoints(track, followRoads: followRoads))
        dismiss()
        onOpen()
    }

    /// The track in a picked file, or the message saying why there isn't one (`readRouteFile`).
    static func read(_ url: URL) async -> Result<RouteImport.Track, RouteImportFailure> {
        do {
            let result = try await GeoImportService.shared.read(file: url)
            guard let track = RouteImport.track(result.collection, fallbackName: GeoRead.baseName(url.lastPathComponent)) else {
                return .failure(RouteImportFailure(key: "library.routeImport.noTrack"))
            }
            return .success(track)
        } catch is GeoRead.ImportError {
            return .failure(RouteImportFailure(key: "library.routeImport.unreadable"))
        } catch {
            return .failure(RouteImportFailure(key: "library.routeImport.failed"))
        }
    }
}

struct RouteImportFailure: Error {
    let key: String.LocalizationValue
}
