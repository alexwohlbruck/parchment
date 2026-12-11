@preconcurrency import MapLibre
import UIKit

/// Draws the day and night shading as an image source, as the web's `daynight-layer.service.ts` does.
/// It never redraws while hidden or while the map moves: the image goes stale and is redrawn on the next show
/// or when the map comes to rest.
@MainActor
final class DayNightOverlay {
    /// Coalesces a dragged time slider into one redraw per pause.
    private static let timeChangeDebounce: Duration = .milliseconds(80)

    private static let quad = MLNCoordinateQuad(
        topLeft: CLLocationCoordinate2D(latitude: DayNight.mercatorLatitudeLimit, longitude: -180),
        bottomLeft: CLLocationCoordinate2D(latitude: -DayNight.mercatorLatitudeLimit, longitude: -180),
        bottomRight: CLLocationCoordinate2D(latitude: -DayNight.mercatorLatitudeLimit, longitude: 180),
        topRight: CLLocationCoordinate2D(latitude: DayNight.mercatorLatitudeLimit, longitude: 180)
    )

    private static let blank = UIGraphicsImageRenderer(size: CGSize(width: 1, height: 1)).image { _ in }

    private weak var style: MLNStyle?
    private var visible = false
    private var time = Date.now
    private var drawnFor: Date?
    private var isMoving = false
    private var pending: Task<Void, Never>?
    private var rendering: Task<Void, Never>?

    /// A new style has no overlay; it goes on top, as the web adds it without an anchor.
    /// With the globe sky lighting the dark side, the overlay leaves the globe's low zooms to it.
    func attach(to style: MLNStyle, globe: Bool) {
        self.style = style
        drawnFor = nil
        let source = MLNImageSource(identifier: DayNight.sourceId, coordinateQuad: Self.quad, image: Self.blank)
        style.addSource(source)
        let layer = MLNRasterStyleLayer(identifier: DayNight.layerId, source: source)
        layer.rasterOpacity = NSExpression(mglJSONObject: DayNight.opacity(globe: globe))
        layer.rasterFadeDuration = NSExpression(forConstantValue: 0)
        layer.isVisible = visible
        style.addLayer(layer)
        redrawIfNeeded()
    }

    func update(visible: Bool, time: Date) {
        let shown = visible && !self.visible
        self.visible = visible
        style?.layer(withIdentifier: DayNight.layerId)?.isVisible = visible
        if time != self.time {
            self.time = time
            pending?.cancel()
            pending = Task { [weak self] in
                try? await Task.sleep(for: Self.timeChangeDebounce)
                guard !Task.isCancelled else { return }
                self?.redrawIfNeeded()
            }
        } else if shown {
            redrawIfNeeded()
        }
    }

    func setMoving(_ moving: Bool) {
        isMoving = moving
        if !moving { redrawIfNeeded() }
    }

    private func redrawIfNeeded() {
        guard visible, !isMoving, drawnFor != time, style != nil else { return }
        let time = self.time
        drawnFor = time
        rendering?.cancel()
        rendering = Task { [weak self] in
            let image = await Task.detached(priority: .userInitiated) { Self.image(at: time) }.value
            guard !Task.isCancelled, let self, let image,
                  let source = self.style?.source(withIdentifier: DayNight.sourceId) as? MLNImageSource
            else { return }
            source.image = image
        }
    }

    private nonisolated static func image(at time: Date) -> UIImage? {
        let width = DayNight.width
        let height = DayNight.height
        let pixels = DayNight.render(date: time)
        guard let provider = CGDataProvider(data: Data(pixels) as CFData),
              let image = CGImage(
                width: width,
                height: height,
                bitsPerComponent: 8,
                bitsPerPixel: 32,
                bytesPerRow: width * 4,
                space: CGColorSpace(name: CGColorSpace.sRGB)!,
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.last.rawValue),
                provider: provider,
                decode: nil,
                shouldInterpolate: true,
                intent: .defaultIntent
              )
        else { return nil }
        return UIImage(cgImage: image)
    }
}
