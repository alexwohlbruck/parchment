import SwiftUI

struct ServerStatusDot: View {
    let status: ServerStatus?

    var body: some View {
        Circle()
            .fill(color)
            .frame(width: 8, height: 8)
            .accessibilityLabel(Text(label))
    }

    private var color: Color {
        switch status {
        case nil, .checking: Color(.systemGray3)
        case .reachable: .green
        case .unreachable: .red
        }
    }

    private var label: LocalizedStringKey {
        switch status {
        case nil, .checking: "server.status.checking"
        case .reachable: "server.status.connected"
        case .unreachable: "server.status.unreachable"
        }
    }
}
