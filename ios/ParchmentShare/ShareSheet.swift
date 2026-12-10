import ParchmentKit
import SwiftUI

/// The place found in what was shared, the collection to save it to, and Save.
struct ShareSheet: View {
    @Bindable var model: ShareModel

    var body: some View {
        NavigationStack {
            content
                .navigationTitle(Text(verbatim: t("platform.share.title")))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(role: .close) { model.cancel() }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(role: .confirm) {
                            Task { await model.save() }
                        } label: {
                            Text(verbatim: t("platform.share.save"))
                        }
                        .disabled(!model.canSave)
                    }
                }
        }
    }

    @ViewBuilder
    private var content: some View {
        switch model.state {
        case .loading:
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        case .signedOut:
            message(t("platform.share.signIn"), systemImage: "person.crop.circle")
        case .notAPlace:
            message(t("platform.share.notAPlace"), systemImage: "mappin.slash")
        case .saved:
            message(t("platform.share.saved"), systemImage: "checkmark.circle.fill")
        case .place(let name, let coordinates):
            List {
                Section {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: name).font(.headline)
                            Text(verbatim: Coordinates.label(coordinates)).font(.subheadline).foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "mappin.circle.fill").foregroundStyle(.red).font(.title2)
                    }
                }
                Section {
                    ForEach(model.collections) { collection in
                        Button {
                            model.collectionId = collection.id
                        } label: {
                            HStack {
                                Text(verbatim: collection.name).foregroundStyle(.primary)
                                Spacer()
                                if model.collectionId == collection.id {
                                    Image(systemName: "checkmark").foregroundStyle(.tint).fontWeight(.semibold)
                                }
                            }
                        }
                    }
                } header: {
                    Text(verbatim: t("platform.share.saveTo"))
                }
            }
        }
    }

    private func message(_ text: String, systemImage: String) -> some View {
        ContentUnavailableView(text, systemImage: systemImage)
    }
}
