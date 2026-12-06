import UIKit

/// The web's `avatar-crop.ts`: an image placed in a square viewport, in viewport points.
nonisolated struct AvatarCrop: Equatable, Sendable {
    static let maxZoom: CGFloat = 4

    var x: CGFloat
    var y: CGFloat
    var zoom: CGFloat

    /// The scale at which the image's shorter side just fills the viewport.
    static func coverScale(_ image: CGSize, viewport: CGFloat) -> CGFloat {
        viewport / min(image.width, image.height)
    }

    /// Centred and just covering the viewport.
    static func initial(_ image: CGSize, viewport: CGFloat) -> AvatarCrop {
        let scale = coverScale(image, viewport: viewport)
        return AvatarCrop(x: (viewport - image.width * scale) / 2, y: (viewport - image.height * scale) / 2, zoom: 1)
    }

    /// Kept covering the whole viewport, with the zoom between 1 and `maxZoom`.
    func clamped(_ image: CGSize, viewport: CGFloat) -> AvatarCrop {
        let zoom = Self.clamp(zoom, 1, Self.maxZoom)
        let scale = Self.coverScale(image, viewport: viewport) * zoom
        return AvatarCrop(
            x: Self.clamp(x, viewport - image.width * scale, 0),
            y: Self.clamp(y, viewport - image.height * scale, 0),
            zoom: zoom
        )
    }

    /// Zoomed with the image point under `focus` held still.
    func zoomed(to zoom: CGFloat, around focus: CGPoint, _ image: CGSize, viewport: CGFloat) -> AvatarCrop {
        let next = Self.clamp(zoom, 1, Self.maxZoom)
        let ratio = next / self.zoom
        return AvatarCrop(x: focus.x - (focus.x - x) * ratio, y: focus.y - (focus.y - y) * ratio, zoom: next)
            .clamped(image, viewport: viewport)
    }

    /// The square of the image, in image pixels, that the viewport shows.
    func sourceRect(_ image: CGSize, viewport: CGFloat) -> CGRect {
        let scale = Self.coverScale(image, viewport: viewport) * zoom
        return CGRect(x: -x / scale, y: -y / scale, width: viewport / scale, height: viewport / scale)
    }

    private static func clamp(_ value: CGFloat, _ low: CGFloat, _ high: CGFloat) -> CGFloat {
        min(max(value, low), high)
    }
}

/// The cropped photo as uploaded: a square of at most 512 px, JPEG at 0.92.
nonisolated enum AvatarImage {
    static let maxSide: CGFloat = 512
    static let quality: CGFloat = 0.92

    /// Drawn upright, so pixel coordinates match what the cropper shows.
    static func upright(_ image: UIImage) -> UIImage {
        guard image.imageOrientation != .up else { return image }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let size = CGSize(width: image.size.width * image.scale, height: image.size.height * image.scale)
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
    }

    /// `image` must be upright with a scale of 1, as `upright` returns.
    static func jpeg(_ image: UIImage, crop: AvatarCrop, viewport: CGFloat) -> Data? {
        let rect = crop.sourceRect(image.size, viewport: viewport)
        let side = min(maxSide, rect.width.rounded())
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let scale = side / rect.width
        let output = UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format).image { _ in
            image.draw(in: CGRect(x: -rect.minX * scale, y: -rect.minY * scale,
                                  width: image.size.width * scale, height: image.size.height * scale))
        }
        return output.jpegData(compressionQuality: quality)
    }
}
