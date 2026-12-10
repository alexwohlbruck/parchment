import ParchmentKit
import SwiftUI
import WidgetKit

/// A widget with nothing to show yet says why in one line, and opens the app.
struct WidgetMessage: View {
    let text: LocalizedStringKey
    var systemImage = "map"

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch family {
        case .accessoryInline:
            Text(text)
        case .accessoryCircular:
            Image(systemName: systemImage).font(.title3)
        default:
            VStack(alignment: .leading, spacing: 6) {
                Image(systemName: systemImage).font(.title3).foregroundStyle(.tint)
                Spacer(minLength: 0)
                Text(text).font(.subheadline.weight(.medium)).foregroundStyle(.secondary).lineLimit(3)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        }
    }
}
