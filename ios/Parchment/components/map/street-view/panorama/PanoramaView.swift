import MetalKit
import SwiftUI
import UIKit

/// One decoded image ready to draw: identity, resolution tier, pixels and camera.
final class PanoramaImage: Sendable {
    let id: String
    let tier: Int
    let image: CGImage
    let camera: PanoramaCameraModel

    init(id: String, tier: Int, image: CGImage, camera: PanoramaCameraModel) {
        self.id = id
        self.tier = tier
        self.image = image
        self.camera = camera
    }
}

/// Metal panorama for street view: draws only on change, looks with pan, zooms with pinch and double tap.
struct PanoramaView: UIViewRepresentable {
    var image: PanoramaImage?
    /// Where to look whenever `aim` changes.
    var angles: PanoramaAngles
    var aim: Int
    var onLook: (PanoramaAngles) -> Void
    var reduceMotion: Bool
    var onTap: (_ heading: Double, _ pitch: Double) -> Void
    /// Reports the large view's horizontal FOV in degrees when it changes (for the map's view cone).
    var onFieldOfView: (Double) -> Void

    func makeCoordinator() -> PanoramaCoordinator { PanoramaCoordinator(self) }

    func makeUIView(context: Context) -> MTKView {
        let view = MTKView(frame: .zero, device: MTLCreateSystemDefaultDevice())
        context.coordinator.attach(to: view)
        return view
    }

    func updateUIView(_ view: MTKView, context: Context) {
        context.coordinator.update(self)
    }

    static func dismantleUIView(_ view: MTKView, coordinator: PanoramaCoordinator) {
        coordinator.detach()
    }
}

private struct PanoramaUniforms {
    var screenToCamera: simd_float3x3
    var textureScale: SIMD2<Float>
    var focal: Float
    var k1: Float
    var k2: Float
    var radialPeak: Float
    var opacity: Float
    var cameraType: Int32
}

private struct PanoramaLayer {
    let id: String
    let tier: Int
    let texture: MTLTexture
    let camera: PanoramaCameraModel
}

private struct PanoramaTransition {
    let start: CFTimeInterval
    let duration: CFTimeInterval
    let narrows: Bool
}

private struct ZoomAnimation {
    let start: CFTimeInterval
    let from: PanoramaAngles
    let to: PanoramaAngles
}

final class PanoramaCoordinator: NSObject, MTKViewDelegate, UIGestureRecognizerDelegate {
    private static let moveDuration: CFTimeInterval = 0.35
    private static let reducedMoveDuration: CFTimeInterval = 0.2
    private static let moveNarrowing = 0.15
    private static let zoomDuration: CFTimeInterval = 0.25
    private static let stopSpeed = 8.0

    private var parent: PanoramaView
    private weak var view: MTKView?
    private var renderer: PanoramaRenderer?

    private var angles: PanoramaAngles
    private var aim: Int
    private var reportedFieldOfView: Double?

    private var current: PanoramaLayer?
    private var previous: PanoramaLayer?
    private var requested: (id: String, tier: Int)?
    private var transition: PanoramaTransition?

    private var velocity = SIMD2<Double>.zero
    private var zoomAnimation: ZoomAnimation?
    private var pinchStartZoom = 0.0
    private var link: CADisplayLink?
    private var lastTick: CFTimeInterval = 0

    init(_ parent: PanoramaView) {
        self.parent = parent
        angles = parent.angles
        aim = parent.aim
    }

    func attach(to view: MTKView) {
        self.view = view
        view.framebufferOnly = true
        view.colorPixelFormat = .bgra8Unorm
        view.clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 1)
        view.backgroundColor = .black
        view.isPaused = true
        view.enableSetNeedsDisplay = true
        view.delegate = self
        renderer = view.device.flatMap { PanoramaRenderer(device: $0, pixelFormat: view.colorPixelFormat) }

        let pan = UIPanGestureRecognizer(target: self, action: #selector(handlePan))
        pan.maximumNumberOfTouches = 1
        let pinch = UIPinchGestureRecognizer(target: self, action: #selector(handlePinch))
        let doubleTap = UITapGestureRecognizer(target: self, action: #selector(handleDoubleTap))
        doubleTap.numberOfTapsRequired = 2
        let tap = UITapGestureRecognizer(target: self, action: #selector(handleTap))
        tap.require(toFail: doubleTap)
        for recognizer in [pan, pinch, doubleTap, tap] as [UIGestureRecognizer] {
            recognizer.delegate = self
            view.addGestureRecognizer(recognizer)
        }
        update(parent)
    }

    func detach() {
        stopTicking()
        view?.delegate = nil
        current = nil
        previous = nil
    }

    func update(_ parent: PanoramaView) {
        self.parent = parent
        if parent.aim != aim {
            aim = parent.aim
            angles = parent.angles
            velocity = .zero
            zoomAnimation = nil
        }
        load(parent.image)
        view?.setNeedsDisplay()
    }

    // MARK: Textures

    private func load(_ image: PanoramaImage?) {
        guard let image else {
            requested = nil
            current = nil
            previous = nil
            transition = nil
            return
        }
        if let requested, requested.id == image.id, requested.tier >= image.tier { return }
        guard let renderer else { return }
        requested = (image.id, image.tier)
        Task { [weak self] in
            guard let texture = await renderer.texture(from: image.image) else { return }
            self?.install(PanoramaLayer(id: image.id, tier: image.tier, texture: texture, camera: image.camera))
        }
    }

    private func install(_ layer: PanoramaLayer) {
        guard let requested, requested.id == layer.id else { return }
        if let current, current.id == layer.id {
            guard layer.tier > current.tier else { return }
            self.current = layer
        } else {
            previous = current
            current = layer
            if previous != nil {
                transition = PanoramaTransition(
                    start: CACurrentMediaTime(),
                    duration: parent.reduceMotion ? Self.reducedMoveDuration : Self.moveDuration,
                    narrows: !parent.reduceMotion
                )
                startTicking()
            }
        }
        view?.setNeedsDisplay()
    }

    // MARK: Drawing

    func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) {
        view.setNeedsDisplay()
    }

    func draw(in view: MTKView) {
        let size = view.drawableSize
        guard size.width > 0, size.height > 0 else { return }
        let aspect = size.width / size.height
        reportFieldOfView(aspect: aspect)
        guard let renderer else { return }

        var passes: [(PanoramaLayer, PanoramaUniforms)] = []
        let progress = transitionProgress()
        if let previous, let transition, progress < 1 {
            let scale = transition.narrows ? 1 - Self.moveNarrowing * progress : 1
            passes.append((previous, uniforms(for: previous, aspect: aspect, opacity: 1, fovScale: scale)))
        }
        if let current {
            let opacity = previous != nil && transition != nil ? progress : 1
            passes.append((current, uniforms(for: current, aspect: aspect, opacity: opacity, fovScale: 1)))
        }
        renderer.draw(passes.map { ($0.texture, $1) }, in: view)
    }

    private func uniforms(for layer: PanoramaLayer, aspect: Double, opacity: Double, fovScale: Double) -> PanoramaUniforms {
        let camera = layer.camera
        let view = camera.clamped(angles, viewportAspect: aspect)
        let matrix = camera.worldToCamera * PanoramaCamera.screenToWorld(view, viewportAspect: aspect, fovScale: fovScale)
        return PanoramaUniforms(
            screenToCamera: simd_float3x3(
                SIMD3<Float>(matrix.columns.0),
                SIMD3<Float>(matrix.columns.1),
                SIMD3<Float>(matrix.columns.2)
            ),
            textureScale: SIMD2<Float>(camera.textureScale),
            focal: Float(camera.focal),
            k1: Float(camera.k1),
            k2: Float(camera.k2),
            radialPeak: Float(camera.radialPeak ?? 0),
            opacity: Float(opacity),
            cameraType: camera.type.rawValue
        )
    }

    private func transitionProgress() -> Double {
        guard let transition else { return 1 }
        let t = min(max((CACurrentMediaTime() - transition.start) / transition.duration, 0), 1)
        return 1 - pow(1 - t, 3)
    }

    private func reportFieldOfView(aspect: Double) {
        let zoom = (current?.camera.clamped(angles, viewportAspect: aspect) ?? angles).zoom
        let fov = PanoramaCamera.horizontalFOV(verticalFOV: PanoramaCamera.verticalFOV(zoom: zoom), aspect: aspect)
        guard reportedFieldOfView.map({ abs($0 - fov) > 0.01 }) ?? true else { return }
        reportedFieldOfView = fov
        let report = parent.onFieldOfView
        DispatchQueue.main.async { report(fov) }
    }

    // MARK: Angles

    private var viewportAspect: Double {
        guard let view, view.bounds.height > 0 else { return 1 }
        return view.bounds.width / view.bounds.height
    }

    private func clamped(_ value: PanoramaAngles) -> PanoramaAngles {
        if let camera = current?.camera { return camera.clamped(value, viewportAspect: viewportAspect) }
        var result = value
        result.zoom = min(max(value.zoom, 0), PanoramaCamera.maxZoom)
        result.pitch = min(max(value.pitch, -PanoramaCamera.maxPitch), PanoramaCamera.maxPitch)
        return result
    }

    private func setAngles(_ value: PanoramaAngles) {
        let next = clamped(value)
        guard next != angles else { return }
        angles = next
        parent.onLook(next)
        view?.setNeedsDisplay()
    }

    private func ndc(_ point: CGPoint) -> SIMD2<Double> {
        guard let view, view.bounds.width > 0, view.bounds.height > 0 else { return .zero }
        let x = Double(point.x / view.bounds.width), y = Double(point.y / view.bounds.height)
        return SIMD2(2 * x - 1, 1 - 2 * y)
    }

    // MARK: Gestures

    func gestureRecognizer(_ a: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith b: UIGestureRecognizer) -> Bool {
        (a is UIPanGestureRecognizer && b is UIPinchGestureRecognizer) || (a is UIPinchGestureRecognizer && b is UIPanGestureRecognizer)
    }

    @objc private func handlePan(_ pan: UIPanGestureRecognizer) {
        guard let view else { return }
        switch pan.state {
        case .began:
            velocity = .zero
            zoomAnimation = nil
            angles = clamped(angles)
        case .changed:
            let t = pan.translation(in: view)
            pan.setTranslation(.zero, in: view)
            setAngles(PanoramaCamera.look(angles, dragBy: SIMD2(t.x, t.y), viewHeight: view.bounds.height))
        case .ended:
            let v = pan.velocity(in: view)
            velocity = SIMD2(v.x, v.y)
            if simd_length(velocity) > Self.stopSpeed { startTicking() } else { velocity = .zero }
        default:
            velocity = .zero
        }
    }

    @objc private func handlePinch(_ pinch: UIPinchGestureRecognizer) {
        switch pinch.state {
        case .began:
            velocity = .zero
            zoomAnimation = nil
            angles = clamped(angles)
            pinchStartZoom = angles.zoom
        case .changed:
            guard pinch.scale > 0 else { return }
            let zoom = pinchStartZoom + log2(Double(pinch.scale))
            let anchor = ndc(pinch.location(in: view))
            setAngles(PanoramaCamera.zoom(angles, to: zoom, anchoredAt: anchor, viewportAspect: viewportAspect))
        default:
            break
        }
    }

    @objc private func handleDoubleTap(_ tap: UITapGestureRecognizer) {
        velocity = .zero
        let from = clamped(angles)
        let to = from.zoom >= PanoramaCamera.maxZoom - 0.01
            ? PanoramaAngles(heading: from.heading, pitch: from.pitch, zoom: 0)
            : PanoramaCamera.zoom(from, to: from.zoom + 1, anchoredAt: ndc(tap.location(in: view)), viewportAspect: viewportAspect)
        if parent.reduceMotion {
            setAngles(to)
        } else {
            zoomAnimation = ZoomAnimation(start: CACurrentMediaTime(), from: from, to: clamped(to))
            startTicking()
        }
    }

    @objc private func handleTap(_ tap: UITapGestureRecognizer) {
        let ray = PanoramaCamera.rayAngles(at: ndc(tap.location(in: view)), view: clamped(angles), viewportAspect: viewportAspect)
        parent.onTap(ray.heading, ray.pitch)
    }

    // MARK: Animation

    private func startTicking() {
        guard link == nil else { return }
        lastTick = CACurrentMediaTime()
        let link = CADisplayLink(target: self, selector: #selector(tick))
        link.preferredFrameRateRange = CAFrameRateRange(minimum: 60, maximum: 120, preferred: 120)
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    private func stopTicking() {
        link?.invalidate()
        link = nil
    }

    @objc private func tick(_ link: CADisplayLink) {
        let now = CACurrentMediaTime()
        let dt = now - lastTick
        lastTick = now

        if simd_length(velocity) > Self.stopSpeed, let view {
            velocity *= pow(UIScrollView.DecelerationRate.normal.rawValue, dt * 1000)
            setAngles(PanoramaCamera.look(angles, dragBy: velocity * dt, viewHeight: view.bounds.height))
        } else {
            velocity = .zero
        }

        if let animation = zoomAnimation {
            let t = min((now - animation.start) / Self.zoomDuration, 1)
            let e = 1 - pow(1 - t, 3)
            let turn = PanoramaCamera.headingDelta(from: animation.from.heading, to: animation.to.heading)
            setAngles(PanoramaAngles(
                heading: animation.from.heading + turn * e,
                pitch: animation.from.pitch + (animation.to.pitch - animation.from.pitch) * e,
                zoom: animation.from.zoom + (animation.to.zoom - animation.from.zoom) * e
            ))
            if t >= 1 { zoomAnimation = nil }
        }

        if transition != nil, transitionProgress() >= 1 {
            transition = nil
            previous = nil
        }

        view?.draw()
        if velocity == .zero, zoomAnimation == nil, transition == nil { stopTicking() }
    }
}

/// Owns the Metal pipeline: loads textures and encodes the draw passes.
private nonisolated final class PanoramaRenderer: @unchecked Sendable {
    private let device: MTLDevice
    private let queue: MTLCommandQueue
    private let pipeline: MTLRenderPipelineState
    private let sampler: MTLSamplerState
    private let loader: MTKTextureLoader

    init?(device: MTLDevice, pixelFormat: MTLPixelFormat) {
        guard let queue = device.makeCommandQueue(),
              let library = device.makeDefaultLibrary() else { return nil }
        let descriptor = MTLRenderPipelineDescriptor()
        descriptor.vertexFunction = library.makeFunction(name: "panoramaVertex")
        descriptor.fragmentFunction = library.makeFunction(name: "panoramaFragment")
        let color = descriptor.colorAttachments[0]!
        color.pixelFormat = pixelFormat
        color.isBlendingEnabled = true
        color.sourceRGBBlendFactor = .one
        color.sourceAlphaBlendFactor = .one
        color.destinationRGBBlendFactor = .oneMinusSourceAlpha
        color.destinationAlphaBlendFactor = .oneMinusSourceAlpha

        let samplerDescriptor = MTLSamplerDescriptor()
        samplerDescriptor.minFilter = .linear
        samplerDescriptor.magFilter = .linear
        samplerDescriptor.mipFilter = .linear
        samplerDescriptor.sAddressMode = .clampToEdge
        samplerDescriptor.tAddressMode = .clampToEdge
        samplerDescriptor.maxAnisotropy = 4

        guard let pipeline = try? device.makeRenderPipelineState(descriptor: descriptor),
              let sampler = device.makeSamplerState(descriptor: samplerDescriptor) else { return nil }
        self.device = device
        self.queue = queue
        self.pipeline = pipeline
        self.sampler = sampler
        loader = MTKTextureLoader(device: device)
    }

    @concurrent func texture(from image: CGImage) async -> MTLTexture? {
        let options: [MTKTextureLoader.Option: Any] = [
            .textureUsage: NSNumber(value: MTLTextureUsage.shaderRead.rawValue),
            .textureStorageMode: NSNumber(value: MTLStorageMode.private.rawValue),
            .allocateMipmaps: true,
            .SRGB: false,
        ]
        guard let texture = try? await loader.newTexture(cgImage: image, options: options) else { return nil }
        guard texture.mipmapLevelCount > 1,
              let buffer = queue.makeCommandBuffer(),
              let blit = buffer.makeBlitCommandEncoder() else { return texture }
        blit.generateMipmaps(for: texture)
        blit.endEncoding()
        buffer.commit()
        return texture
    }

    @MainActor func draw(_ passes: [(MTLTexture, PanoramaUniforms)], in view: MTKView) {
        guard let pass = view.currentRenderPassDescriptor,
              let drawable = view.currentDrawable,
              let buffer = queue.makeCommandBuffer(),
              let encoder = buffer.makeRenderCommandEncoder(descriptor: pass) else { return }
        encoder.setRenderPipelineState(pipeline)
        encoder.setFragmentSamplerState(sampler, index: 0)
        for (texture, uniforms) in passes {
            var uniforms = uniforms
            encoder.setFragmentBytes(&uniforms, length: MemoryLayout<PanoramaUniforms>.stride, index: 0)
            encoder.setFragmentTexture(texture, index: 0)
            encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        }
        encoder.endEncoding()
        buffer.present(drawable)
        buffer.commit()
    }
}
