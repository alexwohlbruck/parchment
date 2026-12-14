import ParchmentKit
import SwiftUI

/// `CreateNote.vue`: a note for mappers at the point under the centre pin, sent as the user's OpenStreetMap account.
struct CreateNoteView: View {
    @Environment(Router.self) private var router
    let query: NoteCreateQuery

    @State private var text: String
    @State private var sending = false
    @FocusState private var focused: Bool

    private let account = OsmAccountService.shared
    @Environment(CentrePinStore.self) private var pin

    init(query: NoteCreateQuery) {
        self.query = query
        _text = State(initialValue: query.text ?? "")
    }

    private var route: AppRoute { .noteCreate(query) }
    private var trimmed: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var point: Coordinates? { pin.owner == route ? pin.point : start }
    private var start: Coordinates? { query.lat.flatMap { lat in query.lng.map { Coordinates(lat: lat, lng: $0) } } }

    var body: some View {
        Group {
            if account.isConnected { form } else { OsmConnectPrompt() }
        }
        .pageBar(title: Text("notes.createNote"))
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { if let start { pin.show(for: route, at: start) } }
        .onDisappear { pin.hide(for: route) }
    }

    private var form: some View {
        List {
            Group {
                Section {
                    HStack(spacing: 10) {
                        NoteBadgeIcon()
                        VStack(alignment: .leading, spacing: 1) {
                            Text("notes.createNote").font(.title3.bold())
                            if let point {
                                Text(verbatim: ContextMenuItems.coordinatesLabel(point)).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                            }
                        }
                    }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                }
                Section {
                    TextField("notes.createPlaceholder", text: $text, axis: .vertical)
                        .lineLimit(4...20)
                        .focused($focused)
                } footer: {
                    Text("notes.createDescription")
                }
                Section {
                    Button { Task { await submit() } } label: {
                        Group {
                            if sending { ProgressView() } else { Label("notes.submitNote", systemImage: "paperplane") }
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .actionButton(.primary)
                    .controlSize(.large)
                    .disabled(trimmed.isEmpty || sending || point == nil)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .groupedList()
        .listSectionSpacing(.compact)
        .contentMargins(.top, 0, for: .scrollContent)
    }

    private func submit() async {
        guard let point else { return }
        sending = true
        defer { sending = false }
        do {
            let note = try await NotesService.shared.create(.init(lat: point.lat, lng: point.lng, text: trimmed, webPlaceId: query.place))
            BannerStore.shared.show(t("notes.noteCreated"))
            router.replace(with: .note(id: String(note.id)))
        } catch {
            BannerStore.shared.error(t("notes.createError"))
        }
    }
}
