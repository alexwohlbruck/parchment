import ParchmentKit
import SwiftUI

/// `NoteDetail.vue`: a note's thread with its status, and, with the OpenStreetMap account connected, a composer pinned
/// below to comment, resolve or reopen.
struct NoteDetailView: View {
    @Environment(MapStore.self) private var map
    let id: String

    private enum Action {
        case comment, close, reopen

        var success: String {
            switch self {
            case .comment: "notes.commentAdded"
            case .close: "notes.noteClosed"
            case .reopen: "notes.noteReopened"
            }
        }

        var failure: String {
            switch self {
            case .comment: "notes.commentError"
            case .close: "notes.closeError"
            case .reopen: "notes.reopenError"
            }
        }
    }

    @State private var note: OsmNote?
    @State private var loading = true
    @State private var text = ""
    @State private var sending: Action?
    @Environment(\.openURL) private var openURL

    private let account = OsmAccountService.shared
    private var route: AppRoute { .note(id: id) }
    private var trimmed: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        thread
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if let note, account.isConnected || account.isConnectOffered { composer(note) }
            }
            .pageBar(title: Text(verbatim: t("notes.noteTitle", ["id": id]))) {
                if let note {
                    Button("notes.viewOnOsm", systemImage: "arrow.up.forward.square") {
                        openURL(account.osmWebURL.appending(path: "note/\(note.id)"))
                    }
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .task(id: id) { await load() }
            .onDisappear {
                if map.selectedPlace?.owner == route { map.selectedPlace = nil }
            }
    }

    private var thread: some View {
        List {
            Group {
                if loading {
                    ForEach(0..<2, id: \.self) { _ in
                        NoteCommentRow(comment: OsmNoteComment(date: "", user: "Placeholder name", text: "A comment of about this length, over two lines"))
                            .redacted(reason: .placeholder)
                    }
                } else if let note {
                    Section {
                        HStack(spacing: 10) {
                            NoteBadgeIcon(closed: note.status == .closed)
                            Text(verbatim: t("notes.noteTitle", ["id": String(note.id)])).font(.title3.bold())
                            Spacer(minLength: 8)
                            ContentActionsMenu(target: .note(note), reportTitle: String(localized: "moderation.reportNote"))
                            Text(note.status == .open ? "notes.open" : "notes.closed")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(note.status == .open ? Color.green : .secondary)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(note.status == .open ? AnyShapeStyle(Color.green.opacity(0.15)) : AnyShapeStyle(.fill.tertiary),
                                            in: Capsule())
                        }
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                    }
                    Section {
                        ForEach(Array(note.comments.filter { !BlocksStore.shared.isBlocked($0.uid.map(AuthorKey.osm)) }.enumerated()),
                                id: \.offset) { _, comment in
                            NoteCommentRow(comment: comment)
                                .listRowBackground(PlatterFill().opacity(comment.isBareAction ? 0 : 1))
                        }
                    }
                } else {
                    ContentUnavailableView("quickEdit.loadErrorTitle", systemImage: "exclamationmark.triangle")
                        .listRowBackground(Color.clear)
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .groupedList()
        .listSectionSpacing(.compact)
        .contentMargins(.top, 0, for: .scrollContent)
        .environment(\.defaultMinListRowHeight, 44)
    }

    @ViewBuilder
    private func composer(_ note: OsmNote) -> some View {
        VStack(spacing: 10) {
            if !account.isConnected {
                OsmConnectButton().actionButton().frame(maxWidth: .infinity)
            } else if note.status == .open {
                TextField("notes.commentPlaceholder", text: $text, axis: .vertical)
                    .lineLimit(2...6)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .background(.fill.tertiary, in: RoundedRectangle(cornerRadius: 18))
                HStack(spacing: 10) {
                    noteAction(.close, trimmed.isEmpty ? "notes.resolve" : "notes.commentAndResolve", "checkmark.circle", prominent: false) {
                        try await NotesService.shared.close(note.id, text: trimmed.nilIfEmpty)
                    }
                    noteAction(.comment, "notes.comment", "paperplane", prominent: true) {
                        try await NotesService.shared.comment(note.id, text: trimmed)
                    }
                    .disabled(trimmed.isEmpty)
                }
            } else {
                noteAction(.reopen, "notes.reopen", "arrow.counterclockwise", prominent: false) {
                    try await NotesService.shared.reopen(note.id, text: trimmed.nilIfEmpty)
                }
            }
        }
        .controlSize(.large)
        .padding(.horizontal, 16)
        .padding(.top, 10)
        .padding(.bottom, 8)
        .background(.bar)
    }

    @ViewBuilder
    private func noteAction(_ action: Action, _ title: LocalizedStringKey, _ symbol: String, prominent: Bool,
                              run: @escaping () async throws -> OsmNote) -> some View {
        let button = Button { Task { await send(action, run) } } label: {
            Group {
                if sending == action { ProgressView() } else { Label(title, systemImage: symbol).lineLimit(1) }
            }
            .frame(maxWidth: .infinity)
        }
        .disabled(sending != nil)
        button.actionButton(prominent ? .primary : .secondary)
    }

    private func send(_ action: Action, _ run: () async throws -> OsmNote) async {
        sending = action
        defer { sending = nil }
        do {
            note = try await run()
            text = ""
            BannerStore.shared.show(t(action.success))
        } catch {
            BannerStore.shared.error(t(action.failure))
        }
    }

    private func load() async {
        guard let noteId = Int(id) else { return loading = false }
        note = NotesStore.shared.note(noteId)
        loading = note == nil
        if let note { show(note) }
        if let fresh = try? await NotesService.shared.fetch(noteId) {
            if note == nil { show(fresh) }
            note = fresh
        }
        loading = false
    }

    private func show(_ note: OsmNote) {
        let point = Coordinates(lat: note.lat, lng: note.lng)
        map.selectedPlace = SelectedPlace(owner: route, center: point)
        map.frame(.fly(point, zoom: 17))
    }
}
