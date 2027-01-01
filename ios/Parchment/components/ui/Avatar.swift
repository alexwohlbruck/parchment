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
                    .foregroundStyle(Theme.primaryForeground)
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

/// An avatar from a picture URL, with initials until it loads or when it can't.
struct RemoteAvatar: View {
    let url: URL?
    let initials: String
    var size: CGFloat = 40

    var body: some View {
        AsyncImage(url: url) { phase in
            if let image = phase.image {
                image.resizable().scaledToFill().frame(width: size, height: size).clipShape(.circle)
            } else {
                Avatar(image: nil, initials: initials, size: size)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}
