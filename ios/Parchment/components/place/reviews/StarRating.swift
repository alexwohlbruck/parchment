import SwiftUI

/// Five stars filled to the rounded rating, as `StarRating.vue`.
struct StarRating: View {
    /// 0–1.
    let rating: Double
    var size: CGFloat = 14

    var body: some View {
        let filled = Int((rating * 5).rounded())
        HStack(spacing: 2) {
            ForEach(1...5, id: \.self) { star in
                Image(systemName: star <= filled ? "star.fill" : "star")
                    .font(.system(size: size * 0.85))
                    .frame(width: size, height: size)
                    .foregroundStyle(star <= filled ? AnyShapeStyle(.orange) : AnyShapeStyle(.quaternary))
            }
        }
        .accessibilityElement()
        .accessibilityLabel(Text(verbatim: "\((rating * 5).formatted(.number.precision(.fractionLength(1)))) / 5"))
    }
}
