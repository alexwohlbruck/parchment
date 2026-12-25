import ParchmentKit
import SwiftUI

/// `CanvasLegend.vue`: a glass card at the map's top leading corner for every data layer that shows, folding to a chip
/// it remembers. It starts folded at compact width.
struct CanvasLegend: View {
    @AppStorage("parchment-canvas-legend-collapsed") private var storedFold: Bool?
    @Environment(\.horizontalSizeClass) private var sizeClass
    private var folded: Bool { storedFold ?? (sizeClass == .compact) }
    private let map = CanvasMapStore.shared

    var body: some View {
        let layers = ((map.editor ?? map.publicCanvas).map { DataLegend.visibleDataLayers($0.body) } ?? [])
        if !layers.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Button { withAnimation(.snappy) { storedFold = !folded } } label: {
                    HStack(spacing: 6) {
                        Text("canvases.legend.title").font(.footnote.weight(.semibold))
                        Image(systemName: "chevron.down").font(.caption2.weight(.semibold)).rotationEffect(.degrees(folded ? -90 : 0))
                    }
                    .frame(minHeight: 28)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
                if !folded {
                    ForEach(layers) { layer in
                        section(layer)
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .frame(maxWidth: 220, alignment: .leading)
            .fixedSize(horizontal: true, vertical: false)
            .glassEffect(.regular, in: .rect(cornerRadius: folded ? 22 : 16))
        }
    }

    @ViewBuilder
    private func section(_ layer: CanvasLayer) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(verbatim: layer.name ?? "").font(.caption.weight(.medium)).foregroundStyle(.secondary).lineLimit(1)
            switch DataLegend.of(layer, color: { ThemeColor.hex($0) }) {
            case .category(_, let items, let other):
                ForEach(items, id: \.self) { swatch($0.color, $0.label) }
                if let other { swatch(other, String(localized: "canvases.legend.other")) }
            case .value(_, let items):
                ForEach(items, id: \.self) { swatch($0.color, $0.label) }
            case .heatmap(let stops):
                LinearGradient(colors: stops.map(Self.color), startPoint: .leading, endPoint: .trailing)
                    .frame(height: 8).clipShape(.capsule)
                HStack {
                    Text("canvases.legend.fewer")
                    Spacer()
                    Text("canvases.legend.more")
                }
                .font(.caption2).foregroundStyle(.secondary)
            case .simple(let color):
                swatch(color, layer.name ?? "")
            }
        }
    }

    private func swatch(_ color: String, _ label: String) -> some View {
        HStack(spacing: 6) {
            Circle().fill(Self.color(color)).frame(width: 10, height: 10)
            Text(verbatim: label).font(.footnote).lineLimit(1)
        }
    }

    private static func color(_ css: String) -> Color {
        Color(uiColor: UIColor(css: CSSColor(css) ?? CSSColor("#a1a1aa")!))
    }
}
