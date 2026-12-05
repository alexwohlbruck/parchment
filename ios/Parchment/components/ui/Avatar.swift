import SwiftUI

/// A round picture, or initials when there is none.
struct Avatar: View {
    let image: UIImage?
    let initials: String
    var size: CGFloat = 40

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
            } else {
                placeholder
                    .font(.system(size: size * 0.4, weight: .semibold, design: .rounded))
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(Theme.primary.gradient)
            }
        }
        .frame(width: size, height: size)
        .clipShape(.circle)
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private var placeholder: some View {
        if initials.isEmpty {
            Image(systemName: "person.fill")
        } else {
            Text(initials)
        }
    }

    /// A still image of the avatar, for places that only take images, such as menus.
    func rendered() -> UIImage? {
        let renderer = ImageRenderer(content: self)
        renderer.scale = UITraitCollection.current.displayScale
        return renderer.uiImage?.withRenderingMode(.alwaysOriginal)
    }
}
