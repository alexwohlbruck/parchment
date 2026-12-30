import ParchmentKit
import SwiftUI

/// `SearchPicker.vue` for Ask's model: recommended models, then OpenRouter's by lab, searchable, or any typed id.
struct ModelPickerView: View {
    @Binding var selection: String
    let models: [LanguageModelOption]
    let loading: Bool

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    private var groups: [ModelPicker.Group] { ModelPicker.groups(models: models, selected: selection, query: query) }
    private var custom: String? { ModelPicker.custom(query, selected: selection, models: models) }

    var body: some View {
        List {
            if let custom {
                Button { choose(custom) } label: {
                    Text(verbatim: t("settings.integrations.fields.model.custom", ["id": custom]))
                }
            }
            ForEach(groups, id: \.heading) { group in
                Section {
                    ForEach(group.options, id: \.id) { row($0, lab: group.heading == .recommended) }
                } header: {
                    Text(verbatim: heading(group.heading))
                }
            }
            if loading {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
        .overlay {
            if !loading, groups.isEmpty, custom == nil {
                ContentUnavailableView("settings.integrations.fields.model.empty", systemImage: "magnifyingglass")
            }
        }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                    prompt: Text("settings.integrations.fields.model.search"))
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .navigationTitle("settings.integrations.fields.model.label")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func row(_ option: ModelPicker.Option, lab: Bool) -> some View {
        Button { choose(option.id) } label: {
            LabeledContent {
                if let detail = ModelPickerView.detail(option, lab: lab) { Text(verbatim: detail) }
            } label: {
                Label {
                    Text(verbatim: option.name).foregroundStyle(Color.primary)
                } icon: {
                    Image(systemName: "checkmark").opacity(option.id == selection ? 1 : 0)
                }
            }
        }
    }

    private func heading(_ heading: ModelPicker.Heading) -> String {
        switch heading {
        case .recommended: t("settings.integrations.fields.model.recommended")
        case .lab(let name): name
        case .other: t("settings.integrations.fields.model.other")
        }
    }

    private func choose(_ id: String) {
        selection = id
        dismiss()
    }

    /// The input price, after the lab for a recommended model, as the web's option detail.
    static func detail(_ option: ModelPicker.Option, lab: Bool) -> String? {
        let price = option.inputPrice.map { price in
            price > 0
                ? t("settings.integrations.fields.model.price", ["price": price.formatted(.number.precision(.fractionLength(0...2)))])
                : t("settings.integrations.fields.model.free")
        }
        let parts = [lab ? option.provider : nil, price].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}
