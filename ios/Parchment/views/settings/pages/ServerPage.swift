import SwiftUI

struct ServerPage: View {
    private enum Choice: Hashable {
        case preset(ServerPreset)
        case custom
    }

    private let server = ServerStore.shared

    @State private var choice: Choice
    @State private var customAddress: String
    @State private var customInvalid = false
    @FocusState private var addressFocused: Bool

    init() {
        let server = ServerStore.shared
        _choice = State(initialValue: server.preset.map(Choice.preset) ?? .custom)
        _customAddress = State(initialValue: server.custom?.absoluteString ?? "")
    }

    var body: some View {
        Form {
            Section {
                Picker("Server", selection: $choice) {
                    ForEach(ServerPreset.allCases) { preset in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(preset.label)
                            Text(ServerURL.display(preset.url))
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                        .tag(Choice.preset(preset))
                    }
                    Text("Custom").tag(Choice.custom)
                }
                .pickerStyle(.inline)
                .labelsHidden()
            }

            if choice == .custom {
                Section {
                    TextField("https://parchment.example.com", text: $customAddress)
                        .keyboardType(.URL)
                        .textContentType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.done)
                        .focused($addressFocused)
                        .onSubmit(applyCustom)
                } header: {
                    Text("Address")
                } footer: {
                    if customInvalid {
                        Text("Start with http:// or https://")
                            .foregroundStyle(.red)
                    }
                }
            }

            Section {
                LabeledContent("Status") {
                    ServerStatusLabel(status: server.status)
                }
                if case .reachable(let version) = server.status {
                    LabeledContent("Version", value: version)
                }
            } footer: {
                Text(ServerURL.display(server.selected))
            }
        }
        .navigationTitle("Server")
        .refreshable { server.checkStatus() }
        .onChange(of: choice) { _, choice in
            switch choice {
            case .preset(let preset):
                customInvalid = false
                server.select(preset.url)
            case .custom:
                if customAddress.isEmpty { addressFocused = true } else { applyCustom() }
            }
        }
    }

    private func applyCustom() {
        guard let url = ServerURL.parse(customAddress) else {
            customInvalid = true
            return
        }
        customInvalid = false
        customAddress = url.absoluteString
        server.select(url)
    }
}
