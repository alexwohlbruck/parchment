#if DEBUG
import ParchmentKit
import SwiftUI

/// Every bullet shape, size and glyph colour on one screen, for the transit bullet screenshots.
struct RouteBulletGallery: View {
    private static let colors = ["0039A6", "FCCC0A", "00933C", "EE352E", "B933AD", "FF6319", "808183", "6CBE45"]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                ForEach(RouteBullet.Size.allCases, id: \.self) { size in
                    VStack(alignment: .leading, spacing: 8) {
                        Text(verbatim: "\(size)").font(.caption).foregroundStyle(.secondary)
                        ForEach(Array(TransitBullets.Shape.allCases.enumerated()), id: \.offset) { index, shape in
                            HStack(spacing: 8) {
                                RouteBullet(label: "7", color: Self.colors[index], shape: shape.rawValue, size: size)
                                RouteBullet(label: "A", color: Self.colors[(index + 1) % 8], shape: shape.rawValue, size: size)
                                RouteBullet(label: "Red", color: Self.colors[(index + 3) % 8], shape: shape.rawValue, size: size)
                                Text(verbatim: shape.rawValue).font(.caption2).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
                VStack(alignment: .leading, spacing: 8) {
                    Text(verbatim: "glyph colour").font(.caption).foregroundStyle(.secondary)
                    HStack(spacing: 8) {
                        RouteBullet(label: "N", color: "FCCC0A", size: .md)
                        RouteBullet(label: "A", color: "0039A6", size: .md)
                        RouteBullet(label: "Q", color: "FCCC0A", textColor: "003300", size: .md)
                        RouteBullet(label: "M15", size: .md)
                        RouteBullet(label: "Ronkonkoma Branch", color: "A626AA", size: .md)
                    }
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Color(.systemBackground))
    }
}
#endif
