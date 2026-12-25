import ParchmentKit
import SwiftUI

/// `AddressField.vue`: search for an address or take the pin's, either filling the `addr:` tags, with the fields
/// themselves once there's an address or on request. Rows only; the caller's section holds them.
struct AddressField: View {
    let tags: [String: String]
    let point: Coordinates?
    let set: TagWriter

    @State private var query = ""
    @State private var results: [Place] = []
    @State private var searching = false
    @State private var locating = false
    @State private var manual = false

    private var summary: String { AddressTags.summary(tags) }

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
            TextField(summary.nilIfEmpty ?? t("quickEdit.address.searchPlaceholder"), text: $query)
                .textContentType(.fullStreetAddress)
                .submitLabel(.search)
            if searching { ProgressView().controlSize(.small) }
        }
        .task(id: query) { await search(query.trimmingCharacters(in: .whitespaces)) }
        ForEach(results, id: \.id) { place in
            Button { apply(AddressTags.tags(place.address?.value)) } label: {
                Text(verbatim: AddressTags.line(place.address?.value).nilIfEmpty ?? place.name?.value ?? "").lineLimit(1)
            }
            .tint(.primary)
        }
        HStack(spacing: 18) {
            if point != nil {
                Button { Task { await usePin() } } label: {
                    Label("quickEdit.address.usePin", systemImage: "mappin").opacity(locating ? 0 : 1)
                        .overlay { if locating { ProgressView().controlSize(.small) } }
                }
                .disabled(locating)
            }
            Button { manual.toggle() } label: { Label("quickEdit.address.editManually", systemImage: "pencil") }
        }
        .buttonStyle(.borderless)
        .font(.footnote.weight(.medium))
        if manual || !summary.isEmpty {
            ForEach(FieldWidget.addressKeys, id: \.self) { key in
                TagTextRow(label: t("quickEdit.\(key.replacingOccurrences(of: "addr:", with: "address."))"), placeholder: nil,
                           value: tags[key] ?? "", keyboard: key == "addr:postcode" ? .numbersAndPunctuation : .default) { set(key, $0) }
            }
        }
    }

    private func search(_ text: String) async {
        guard text.count >= 3 else { return results = [] }
        try? await Task.sleep(for: .milliseconds(300))
        guard !Task.isCancelled else { return }
        searching = true
        defer { searching = false }
        let found = (try? await PlaceService.shared.forwardGeocode(text, near: point, limit: 5)) ?? []
        guard !Task.isCancelled else { return }
        results = found.filter { AddressTags.isSuggestion($0.address?.value) }
    }

    private func usePin() async {
        guard let point else { return }
        locating = true
        defer { locating = false }
        guard let place = try? await PlaceService.shared.reverseGeocode(point) else { return }
        apply(AddressTags.tags(place.address?.value))
    }

    private func apply(_ address: [String: String]) {
        guard !address.isEmpty else { return }
        for (key, value) in address { set(key, value) }
        query = ""
        results = []
    }
}
