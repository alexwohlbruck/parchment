import ParchmentKit
import SwiftUI

/// The builder's save dialog: a name, a description, and for a new route whether it's private.
struct RouteSaveSheet: View {
    let store: RouteBuilderStore
    let onSaved: (SavedRoute) -> Void

    @State private var name = ""
    @State private var description = ""
    @State private var isPrivate = false
    @State private var saving = false
    @State private var failed = false
    @FocusState private var nameFocused: Bool
    @Environment(\.dismiss) private var dismiss

    private var isEditing: Bool { store.editingRouteId != nil }
    private var title: LocalizedStringKey { isEditing ? "library.routeBuilder.save.changes" : "library.routeBuilder.save.route" }

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section {
                    TextField("library.routeBuilder.save.namePlaceholder", text: $name)
                        .focused($nameFocused)
                        .submitLabel(.done)
                        .onSubmit(save)
                    TextField("library.routeBuilder.save.descriptionPlaceholder", text: $description, axis: .vertical)
                        .lineLimit(3...6)
                } footer: {
                    Text("library.routeBuilder.save.description")
                }
                if !isEditing {
                    Section {
                        Toggle(isOn: $isPrivate) {
                            Text("library.routeBuilder.save.private")
                            Text("library.routeBuilder.save.privateHint")
                        }
                    }
                }
                if failed {
                    Text("library.routeBuilder.errors.saveFailed").foregroundStyle(.red)
                }
            }
            .navigationTitle(Text(title))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) { Button(role: .cancel) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if saving {
                        ProgressView()
                    } else {
                        Button(role: .confirm, action: save) { Text("general.save") }
                            .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear {
            name = store.suggestedName
            nameFocused = true
        }
    }

    private func save() {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty, !saving else { return }
        saving = true
        failed = false
        Task {
            defer { saving = false }
            do {
                let saved = try await store.save(name: trimmed, description: description.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
                                                 isPrivate: isPrivate)
                onSaved(saved)
            } catch {
                failed = true
            }
        }
    }
}
