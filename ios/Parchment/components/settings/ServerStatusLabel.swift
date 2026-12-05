import SwiftUI

struct ServerStatusLabel: View {
    let status: ServerStatus?

    var body: some View {
        switch status {
        case nil, .checking:
            Text("Checking…")
        case .reachable:
            labelled("Connected", .green)
        case .unreachable:
            labelled("Can't connect", .red)
        }
    }

    private func labelled(_ text: String, _ color: Color) -> some View {
        HStack(spacing: 6) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(text)
        }
    }
}
