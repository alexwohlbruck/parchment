@testable import Parchment
@testable import ParchmentKit
import Testing
import UIKit

struct AvatarCropTests {
    private let landscape = CGSize(width: 800, height: 400)
    private let viewport: CGFloat = 200

    @Test func startsCentredWithTheShortSideFilling() {
        let crop = AvatarCrop.initial(landscape, viewport: viewport)
        #expect(crop == AvatarCrop(x: -100, y: 0, zoom: 1))
        let rect = crop.sourceRect(landscape, viewport: viewport)
        #expect(rect.minX == 200)
        #expect(abs(rect.minY) < 1e-9)
        #expect(rect.width == 400)
    }

    @Test func neverUncoversTheViewport() {
        #expect(AvatarCrop(x: 50, y: 30, zoom: 1).clamped(landscape, viewport: viewport) == AvatarCrop(x: 0, y: 0, zoom: 1))
        #expect(AvatarCrop(x: -999, y: -999, zoom: 1).clamped(landscape, viewport: viewport) == AvatarCrop(x: -200, y: 0, zoom: 1))
    }

    @Test func limitsZoom() {
        #expect(AvatarCrop(x: 0, y: 0, zoom: 0.5).clamped(landscape, viewport: viewport).zoom == 1)
        #expect(AvatarCrop(x: 0, y: 0, zoom: 99).clamped(landscape, viewport: viewport).zoom == AvatarCrop.maxZoom)
    }

    @Test func zoomKeepsThePointUnderTheFocus() {
        let start = AvatarCrop.initial(landscape, viewport: viewport)
        let before = start.sourceRect(landscape, viewport: viewport)
        let after = start.zoomed(to: 2, around: CGPoint(x: 100, y: 100), landscape, viewport: viewport)
            .sourceRect(landscape, viewport: viewport)
        #expect(after.width == before.width / 2)
        #expect(abs(after.midX - before.midX) < 1e-9)
        #expect(abs(after.midY - before.midY) < 1e-9)
    }

    @Test func aLargePhotoBecomesASmallSquareJpeg() throws {
        let size = CGSize(width: 4000, height: 3000)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let photo = UIGraphicsImageRenderer(size: size, format: format).image { context in
            for i in 0..<40 {
                UIColor(hue: CGFloat(i) / 40, saturation: 0.8, brightness: 0.9, alpha: 1).setFill()
                context.fill(CGRect(x: CGFloat(i) * 100, y: 0, width: 100, height: 3000))
            }
        }
        let jpeg = try #require(AvatarImage.jpeg(photo, crop: .initial(size, viewport: 256), viewport: 256))
        let decoded = try #require(UIImage(data: jpeg))
        #expect(decoded.size == CGSize(width: 512, height: 512))
        #expect(jpeg.count < 2_000_000)
    }
}
