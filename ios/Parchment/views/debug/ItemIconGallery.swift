#if DEBUG
import SwiftUI

/// Every `ItemIcon` state on one screen, for the item-icons screenshots.
struct ItemIconGallery: View {
    private let grid = [GridItem(.adaptive(minimum: 40), spacing: 8)]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                row("Solid") {
                    LazyVGrid(columns: grid, alignment: .leading, spacing: 8) {
                        ForEach(ThemeColor.allCases, id: \.self) { ItemIcon("Bookmark", color: $0) }
                    }
                }
                row("Ghost") {
                    LazyVGrid(columns: grid, alignment: .leading, spacing: 8) {
                        ForEach(ThemeColor.allCases, id: \.self) { ItemIcon("Bookmark", color: $0, variant: .ghost) }
                    }
                }
                row("Sizes") {
                    HStack(alignment: .bottom, spacing: 8) {
                        ForEach(ItemIcon.Size.allCases, id: \.self) { ItemIcon("TrainFront", size: $0) }
                    }
                }
                row("Maki") {
                    HStack(spacing: 8) {
                        ForEach(["bus", "restaurant", "park", "marker"], id: \.self) {
                            ItemIcon($0, iconPack: .maki, color: .forest)
                        }
                    }
                }
                row("Custom colour") {
                    HStack(spacing: 8) {
                        ItemIcon("MapPin", customColor: "#2a9d8f")
                        ItemIcon("MapPin", variant: .ghost, customColor: "#2a9d8f")
                    }
                }
                row("Circle, plain, unknown") {
                    HStack(spacing: 8) {
                        ItemIcon("Star", color: .amber, shape: .circle)
                        ItemIcon("Star", plain: true)
                        ItemIcon("NoSuchIcon", color: .violet)
                    }
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Color(uiColor: .systemBackground))
    }

    private func row(_ title: String, @ViewBuilder content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(verbatim: title)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(.secondary)
            content()
        }
    }
}
#endif
