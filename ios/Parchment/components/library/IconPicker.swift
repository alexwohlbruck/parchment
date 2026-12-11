import SwiftUI

/// `IconPicker.vue` as a pushed page: the theme colours, then Lucide or Maki icons with a search.
struct IconPicker: View {
    @Binding var look: IconLook
    /// Layer groups and canvases take a Lucide icon only; groups take no colour either.
    var showsColors = true
    var lucideOnly = false
    @State private var query = ""
    @State private var pack: IconPack

    init(look: Binding<IconLook>, showsColors: Bool = true, lucideOnly: Bool = false) {
        _look = look
        self.showsColors = showsColors
        self.lucideOnly = lucideOnly
        _pack = State(initialValue: lucideOnly ? .lucide : look.wrappedValue.iconPack)
    }

    /// `THEME_COLORS`, in the web's order.
    static let colors: [ThemeColor] = [.compass, .coral, .amber, .peach, .citrine, .olive, .forest, .moss, .teal, .sky, .cobalt,
                                       .periwinkle, .indigo, .violet, .iris, .magenta, .ink, .parchment]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if showsColors { colors }
                if !lucideOnly {
                    Picker("general.icon", selection: $pack) {
                        Text("iconPicker.tabs.lucide").tag(IconPack.lucide)
                        Text("iconPicker.tabs.maki").tag(IconPack.maki)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 16)
                }
                icons
            }
            .padding(.vertical, 12)
        }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always))
        .navigationTitle("general.icon")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var colors: some View {
                ScrollView(.horizontal) {
                    HStack(spacing: 10) {
                        ForEach(Self.colors, id: \.self) { color in
                            Button {
                                look.color = color.rawValue
                            } label: {
                                Circle()
                                    .fill(color.solid.background)
                                    .overlay(Circle().fill(color.solid.foreground).padding(9))
                                    .frame(width: 32, height: 32)
                                    .overlay {
                                        if look.color == color.rawValue {
                                            Circle().strokeBorder(Theme.primary, lineWidth: 2).padding(-3)
                                        }
                                    }
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(Text(verbatim: color.rawValue))
                            .accessibilityAddTraits(look.color == color.rawValue ? .isSelected : [])
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 4)
                }
                .scrollIndicators(.hidden)
    }

    private var icons: some View {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 44), spacing: 8)], spacing: 8) {
                    ForEach(names, id: \.self) { name in
                        let selected = look.icon == name && look.iconPack == pack
                        Button {
                            look = IconLook(icon: name, iconPack: pack, color: look.color)
                        } label: {
                            ItemIcon(name, iconPack: pack, color: ThemeColor(rawValue: look.color) ?? .cobalt, size: .md,
                                     variant: selected ? .solid : .ghost)
                                .frame(width: 44, height: 44)
                                .overlay {
                                    if selected {
                                        RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(Theme.primary, lineWidth: 2)
                                    }
                                }
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(Text(verbatim: name))
                    }
                }
                .padding(.horizontal, 16)
    }

    private var names: [String] {
        let all = pack == .lucide ? LucideIcon.allNames : MakiIcon.allNames
        let needle = query.trimmingCharacters(in: .whitespaces).lowercased().replacingOccurrences(of: " ", with: "")
        guard !needle.isEmpty else { return all }
        return all.filter { $0.lowercased().replacingOccurrences(of: "-", with: "").contains(needle) }
    }
}
