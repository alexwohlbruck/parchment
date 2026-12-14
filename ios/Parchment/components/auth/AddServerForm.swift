import ParchmentKit
import SwiftUI

struct AddServerForm: View {
    var onAdd: () -> Void

    @State private var address = ""
    @State private var error: ServerURLError?
    @FocusState private var focused: Bool

    var body: some View {
        GroupedForm {
            Section {
                TextField(text: $address, prompt: Text(verbatim: ServerURL.example)) {
                    Text("auth.signIn.server")
                }
                    .keyboardType(.URL)
                    .textContentType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.done)
                    .focused($focused)
                    .onSubmit(add)
                    .onChange(of: address) { error = nil }
            } footer: {
                if let error {
                    Text(error.message).foregroundStyle(.red)
                } else {
                    Text("auth.server.addDescription")
                }
            }
        }
        .navigationTitle("auth.server.addTitle")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("general.add", action: add)
                    .disabled(address.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }
        .onAppear { focused = true }
    }

    private func add() {
        switch ServerURL.validate(address) {
        case .success(let url):
            ServerStore.shared.select(url)
            onAdd()
        case .failure(let failure):
            error = failure
        }
    }
}
