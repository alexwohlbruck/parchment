@preconcurrency import MapLibre
import UIKit

/// The web's `UserLocationMarker.vue` in dot mode: the primary dot, its accuracy ring pulsing three times, and the
/// compass beam, map-aligned and as wide as the compass is unsure. Hidden while guidance draws its own marker.
final class UserLocationDotView: MLNUserLocationAnnotationView {
    private static let size: CGFloat = 48
    private static let beamSize: CGFloat = 72
    private static let accuracyBucket = 5.0

    private let beamTurn = CALayer()
    private let beam = CALayer()
    private let ring = CALayer()
    private let dot = CALayer()
    private var shown: (heading: Double?, spread: Double)?
    private var turned: Double?
    private var accuracyShown: Int?
    private var tint: UIColor?

    /// Set while guidance draws its own marker in the dot's place.
    var isSuppressed = false {
        didSet { for sub in [beamTurn, ring, dot] { sub.isHidden = isSuppressed } }
    }

    override init(annotation: MLNAnnotation?, reuseIdentifier: String?) {
        super.init(annotation: annotation, reuseIdentifier: reuseIdentifier)
        frame = CGRect(x: 0, y: 0, width: Self.size, height: Self.size)
        let mid = CGPoint(x: Self.size / 2, y: Self.size / 2)

        beamTurn.frame = bounds
        beam.bounds = CGRect(x: 0, y: 0, width: Self.beamSize, height: Self.beamSize)
        beam.anchorPoint = CGPoint(x: 0.5, y: 1)
        beam.position = mid
        beam.opacity = 0
        beamTurn.addSublayer(beam)

        ring.bounds = CGRect(x: 0, y: 0, width: 40, height: 40)
        ring.position = mid
        ring.cornerRadius = 20
        ring.opacity = 0

        dot.bounds = CGRect(x: 0, y: 0, width: 14, height: 14)
        dot.position = mid
        dot.cornerRadius = 7
        dot.borderWidth = 2.5
        dot.borderColor = UIColor.white.cgColor
        dot.shadowColor = UIColor.black.cgColor
        dot.shadowOpacity = 0.3
        dot.shadowRadius = 2
        dot.shadowOffset = CGSize(width: 0, height: 1)

        for sub in [beamTurn, ring, dot] { layer.addSublayer(sub) }
        isAccessibilityElement = false
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    override func update() {
        guard let mapView, let userLocation else { return }
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        paint(Theme.primaryUIColor.resolvedColor(with: traitCollection))
        pulseOnAccuracy(userLocation.location?.horizontalAccuracy)
        aim(userLocation, mapBearing: mapView.direction)
        CATransaction.commit()
    }

    private func paint(_ color: UIColor) {
        guard color != tint else { return }
        tint = color
        dot.backgroundColor = color.cgColor
        ring.backgroundColor = color.withAlphaComponent(0.2).cgColor
        beam.contents = Self.beamImage(color).cgImage
    }

    /// The web remounts the marker when accuracy crosses a 5 m bucket, which replays the pulse.
    private func pulseOnAccuracy(_ accuracy: CLLocationAccuracy?) {
        let bucket = accuracy.flatMap { $0 >= 0 ? Int($0 / Self.accuracyBucket) : nil } ?? -1
        guard bucket != accuracyShown else { return }
        accuracyShown = bucket
        let scale = CAKeyframeAnimation(keyPath: "transform.scale")
        scale.values = [0.8, 1.6, 1.6]
        scale.keyTimes = [0, 0.7, 1]
        let fade = CAKeyframeAnimation(keyPath: "opacity")
        fade.values = [0.6, 0, 0]
        fade.keyTimes = [0, 0.7, 1]
        let pulse = CAAnimationGroup()
        pulse.animations = [scale, fade]
        pulse.duration = 2.5
        pulse.repeatCount = 3
        pulse.timingFunction = CAMediaTimingFunction(name: .easeOut)
        ring.add(pulse, forKey: "pulse")
    }

    private func aim(_ userLocation: MLNUserLocation, mapBearing: Double) {
        var compass = userLocation.heading.flatMap { $0.trueHeading >= 0 ? $0.trueHeading : $0.magneticHeading >= 0 ? $0.magneticHeading : nil }
        var accuracy = userLocation.heading?.headingAccuracy
        #if DEBUG
        if compass == nil, let fake = LaunchOptions.heading { (compass, accuracy) = (fake.degrees, fake.accuracy) }
        #endif
        let course = userLocation.location.flatMap { $0.course >= 0 ? $0.course : nil }
        let next = UserHeading.beam(compass: compass, compassAccuracy: accuracy, course: course)
        if UserHeading.changed(from: shown, to: next) {
            beam.opacity = next.heading == nil ? 0 : 1
            if next.heading != nil {
                CATransaction.setDisableActions(false)
                CATransaction.setAnimationDuration(0.3)
                beam.setAffineTransform(CGAffineTransform(scaleX: next.spread, y: 1))
                CATransaction.setDisableActions(true)
            }
            shown = next
        }
        guard let heading = shown?.heading else { return }
        let angle = heading - mapBearing
        guard turned.map({ abs($0 - angle) >= 0.5 }) ?? true else { return }
        turned = angle
        beamTurn.setAffineTransform(CGAffineTransform(rotationAngle: angle * .pi / 180))
    }

    /// The web's cone from the dot's centre, its radial gradient (50 %, 18 % at 55 %, then clear) blurred by 2 pt.
    private static func beamImage(_ color: UIColor) -> UIImage {
        let size = CGSize(width: beamSize, height: beamSize)
        let format = UIGraphicsImageRendererFormat()
        format.scale = UIScreen.main.scale
        let sharp = UIGraphicsImageRenderer(size: size, format: format).image { context in
            let cone = UIBezierPath()
            cone.move(to: CGPoint(x: 36, y: 72))
            cone.addLine(to: CGPoint(x: 6, y: 12))
            cone.addQuadCurve(to: CGPoint(x: 66, y: 12), controlPoint: CGPoint(x: 36, y: 2))
            cone.close()
            cone.addClip()
            let colors = [0.5, 0.18, 0].map { color.withAlphaComponent($0).cgColor } as CFArray
            guard let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0, 0.55, 1]) else { return }
            let apex = CGPoint(x: 36, y: 72)
            context.cgContext.drawRadialGradient(gradient, startCenter: apex, startRadius: 0, endCenter: apex, endRadius: 65, options: [])
        }
        guard let input = CIImage(image: sharp), let blur = CIFilter(name: "CIGaussianBlur") else { return sharp }
        blur.setValue(input, forKey: kCIInputImageKey)
        blur.setValue(2 * format.scale, forKey: kCIInputRadiusKey)
        guard let output = blur.outputImage?.cropped(to: input.extent),
              let image = CIContext().createCGImage(output, from: input.extent) else { return sharp }
        return UIImage(cgImage: image, scale: format.scale, orientation: .up)
    }
}
