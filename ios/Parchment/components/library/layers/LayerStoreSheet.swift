import ParchmentKit
import SwiftUI

/// `LayerStoreDialog.vue`: the store's bundles as cards, each pushing its detail, with Add or Added.
struct LayerStoreSheet: View {
    let edits: LayerEditsStore

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("layers.store.description")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    if items.isEmpty {
                        ContentUnavailableView(String(localized: "layers.store.empty"), systemImage: "square.stack.3d.up")
                    } else {
                        if items.allSatisfy(\.added) {
                            Text("layers.store.allAdded").font(.footnote).foregroundStyle(.secondary)
                        }
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                            ForEach(items) { item in
                                NavigationLink(value: item) { LayerStoreCard(item: item, edits: edits) }
                                    .buttonStyle(.plain)
                            }
                        }
                    }
                }
                .padding(16)
            }
            .navigationTitle("layers.store.title")
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(for: LayerStoreItems.Item.self) { item in
                LayerStoreDetail(templateId: item.templateId, edits: edits)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("general.close", systemImage: "xmark") { dismiss() }
                }
            }
        }
    }

    private var items: [LayerStoreItems.Item] { edits.storeItems }
}

private struct LayerStoreCard: View {
    let item: LayerStoreItems.Item
    let edits: LayerEditsStore

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ItemIcon(item.icon ?? LucideIcon.fallback, iconPack: .lucide, color: .cobalt, size: .md, variant: .ghost)
                .overlay(alignment: .bottomTrailing) {
                    if item.added {
                        Image(systemName: "checkmark.circle.fill").scaledFont(14, relativeTo: .subheadline).foregroundStyle(Theme.primary)
                            .background(Color(.systemBackground), in: .circle).offset(x: 4, y: 4)
                    }
                }
            Text(verbatim: item.name).font(.subheadline.weight(.semibold)).lineLimit(1)
            if let description = item.description {
                Text(verbatim: description).font(.caption).foregroundStyle(.secondary).lineLimit(2, reservesSpace: true)
            }
            Text(t("layers.store.layers", ["count": item.layers.count], count: item.layers.count))
                .font(.caption).foregroundStyle(.secondary)
            LayerStoreAddButton(item: item, edits: edits)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(.fill.quaternary, in: .rect(cornerRadius: 16, style: .continuous))
        .contentShape(.rect(cornerRadius: 16))
    }
}

private struct LayerStoreAddButton: View {
    let item: LayerStoreItems.Item
    let edits: LayerEditsStore

    var body: some View {
        if item.added {
            Label("layers.store.inLibrary", systemImage: "checkmark")
                .font(.caption.weight(.medium))
                .foregroundStyle(.secondary)
                .frame(minHeight: 28)
        } else {
            Button("layers.store.add", systemImage: "plus") { Task { await edits.add(item) } }
                .font(.caption.weight(.medium))
                .buttonStyle(.bordered)
                .controlSize(.small)
                .disabled(edits.adding.contains(item.templateId))
        }
    }
}

/// `LayerStoreDetail.vue`: a bundle's icon, description, Add, and its layers by subgroup.
private struct LayerStoreDetail: View {
    let templateId: String
    let edits: LayerEditsStore


    var body: some View {
        List {
            if let item {
                Section {
                    VStack(alignment: .leading, spacing: 10) {
                        ItemIcon(item.icon ?? LucideIcon.fallback, iconPack: .lucide, color: .cobalt, size: .lg, variant: .ghost)
                        if let description = item.description {
                            Text(verbatim: description).font(.subheadline).foregroundStyle(.secondary)
                        }
                        LayerStoreAddButton(item: item, edits: edits)
                    }
                    .padding(.vertical, 4)
                }
                Section(t("layers.store.includes", ["count": item.layers.count], count: item.layers.count)) {
                    ForEach(item.layers, id: \.templateId) { layer in
                        HStack(spacing: 10) {
                            ItemIcon(layer.icon ?? LucideIcon.fallback, iconPack: .lucide, color: .cobalt, size: .sm, variant: .ghost)
                            VStack(alignment: .leading, spacing: 0) {
                                Text(verbatim: layer.name)
                                if let group = layer.groupName { Text(verbatim: group).font(.caption).foregroundStyle(.secondary) }
                            }
                        }
                        .frame(minHeight: 36)
                    }
                }
            }
        }
        .navigationTitle(item?.name ?? "")
        .navigationBarTitleDisplayMode(.inline)

    }

    private var item: LayerStoreItems.Item? { edits.storeItems.first { $0.templateId == templateId } }
}
