import ParchmentKit
import SwiftUI

/// `QuickEditHeader.vue`: the place type's icon (a chain's logo when it's one), the title, and what goes under it.
struct QuickEditHeader<Caption: View>: View {
    let title: String
    var preset: PresetSummary?
    var brandLogo: URL?
    @ViewBuilder var caption: Caption

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            icon
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: title).font(.title3.bold()).lineLimit(2)
                caption.font(.footnote).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
        }
    }

    @ViewBuilder private var icon: some View {
        if let brandLogo {
            BrandLogo(url: brandLogo, name: title)
        } else if let preset {
            PresetIcon(preset: preset)
        } else {
            Image(systemName: "pencil")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 32, height: 32)
                .background(Color(red: 0x05 / 255, green: 0x96 / 255, blue: 0x69 / 255), in: Circle())
        }
    }
}

/// `PresetIcon.vue`: the app's POI icon for a place type, in its category colour.
struct PresetIcon: View {
    let preset: PresetSummary
    var size: ItemIcon.Size = .sm

    @Environment(\.colorScheme) private var colorScheme
    private let palette = CategoryPaletteStore.shared

    var body: some View {
        ItemIcon(preset.iconName ?? "MapPin", iconPack: preset.iconPack == "maki" ? .maki : .lucide, size: size, variant: .solid,
                 customColor: palette.color(preset.iconCategory, dark: colorScheme == .dark), shape: .circle)
    }
}

/// `BrandLogo.vue`: a chain's logo, or its initial while there's none.
struct BrandLogo: View {
    let url: URL?
    let name: String

    var body: some View {
        AsyncImage(url: url) { image in
            image.resizable().scaledToFit().padding(3).background(.white)
        } placeholder: {
            Text(verbatim: String(name.prefix(1)).uppercased()).font(.subheadline.weight(.semibold)).foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, maxHeight: .infinity).background(.fill.secondary)
        }
        .frame(width: 32, height: 32)
        .clipShape(Circle())
        .accessibilityHidden(true)
    }
}
