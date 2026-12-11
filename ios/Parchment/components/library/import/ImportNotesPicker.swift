import ParchmentKit
import SwiftUI

/// `ImportNotesPicker.vue`: imported places OpenStreetMap doesn't have yet, up to `maxNotes` of them picked to leave a
/// note asking mappers to add them. Notes are public and carry the user's OSM name, so nothing starts picked.
struct ImportNotesPicker: View {
    let places: [LibraryImportModel.UnmappedPlace]
    let outcomes: [LibraryImportService.NoteOutcome]?
    let busy: Bool
    let submit: ([LibraryImportModel.UnmappedPlace]) -> Void

    @State private var picked: Set<String> = []
    @State private var connecting = false
    @Environment(\.webAuthenticationSession) private var webAuthentication

    private let integrations = IntegrationsStore.shared
    private let auth = AuthStore.shared

    private var full: Bool { picked.count >= LibraryImportModel.maxNotes }

    var body: some View {
        Section {
            if let outcomes {
                Text(Self.tally(outcomes)).font(.subheadline)
            } else if integrations.osmDisplayName == nil {
                Button(action: connect) {
                    HStack {
                        Label("libraryImport.notes.connect", systemImage: "link")
                        if connecting { Spacer(); ProgressView() }
                    }
                }
                .disabled(connecting || !OsmConnectService.isOffered(server: auth.server))
            } else {
                ForEach(places) { place in
                    let on = picked.contains(place.id)
                    Button { toggle(place.id) } label: {
                        HStack {
                            Text(verbatim: place.name).foregroundStyle(.primary).lineLimit(1)
                            Spacer()
                            if on { Image(systemName: "checkmark").foregroundStyle(.tint).fontWeight(.semibold) }
                        }
                    }
                    .disabled(full && !on)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
                Button {
                    submit(places.filter { picked.contains($0.id) })
                } label: {
                    HStack {
                        Label(t("libraryImport.notes.submit", ["count": picked.count], count: picked.count), systemImage: "text.bubble")
                        if busy { Spacer(); ProgressView() }
                    }
                }
                .disabled(picked.isEmpty || busy)
            }
        } header: {
            Text(t("libraryImport.notes.title", ["count": places.count], count: places.count))
        } footer: {
            if outcomes == nil { Text(t("libraryImport.notes.description", ["max": LibraryImportModel.maxNotes])) }
        }
    }

    /// One phrase per outcome, in the order they first appear.
    static func tally(_ outcomes: [LibraryImportService.NoteOutcome]) -> String {
        var order: [LibraryImportService.NoteOutcome] = []
        var counts: [LibraryImportService.NoteOutcome: Int] = [:]
        for outcome in outcomes {
            if counts[outcome] == nil { order.append(outcome) }
            counts[outcome, default: 0] += 1
        }
        return order.map { t("libraryImport.notes.outcomes.\($0.rawValue)", ["count": counts[$0]!], count: counts[$0]!) }
            .joined(separator: " · ")
    }

    private func toggle(_ id: String) {
        if picked.contains(id) { picked.remove(id) } else if !full { picked.insert(id) }
    }

    private func connect() {
        connecting = true
        Task {
            defer { connecting = false }
            _ = await OsmConnectService().connect(server: auth.server, session: webAuthentication)
        }
    }
}
