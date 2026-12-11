import ParchmentKit
import SwiftUI

/// The saved servers, presented as a sheet from the sign-in screen.
struct ServerPicker: View {
    @Environment(\.dismiss) private var dismiss
    private let servers = ServerStore.shared

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(servers.saved, id: \.self) { server in
                        row(for: server)
                    }
                }

                Section {
                    NavigationLink {
                        AddServerForm(onAdd: { dismiss() })
                    } label: {
                        Label("auth.server.addCustom", systemImage: "plus")
                    }
                }
            }
            .navigationTitle("auth.signIn.server")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(role: .close) { dismiss() }
                }
            }
            .refreshable { servers.checkStatus() }
        }
        .sheetDetents([.medium, .large])
        .task { servers.checkStatus() }
    }

    private func row(for server: URL) -> some View {
        Button {
            servers.select(server)
            dismiss()
        } label: {
            HStack(spacing: 12) {
                ServerStatusDot(status: servers.statuses[server])
                Text(ServerURL.display(server))
                Spacer()
                if server == servers.selected {
                    Image(systemName: "checkmark")
                        .fontWeight(.semibold)
                        .foregroundStyle(Theme.primary)
                }
            }
        }
        .tint(.primary)
        .accessibilityAddTraits(server == servers.selected ? .isSelected : [])
        .swipeActions {
            if servers.canRemove(server) {
                Button(role: .destructive) {
                    servers.remove(server)
                } label: {
                    Label("general.remove", systemImage: "trash")
                }
                .accessibilityLabel(Text(verbatim: t("auth.server.remove", ["name": ServerURL.display(server)])))
            }
        }
    }
}
