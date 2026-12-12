import ParchmentKit
import SwiftUI

/// The live map (31i, exception E7): server raster tiles and watch-drawn overlays in one `Canvas`. Interactive, it pans
/// with a drag that coasts, zooms with the Crown and a double-tap, and selects pins; as a preview it only draws.
struct MapCanvasView: View {
    let overlays: MapOverlays
    let interactive: Bool
    @Binding var selected: String?
    /// Touch and hold (31n).
    var onLongPress: (() -> Void)?
    @State private var model: MapCameraModel
    @State private var tiles = MapTileStore.shared
    @State private var location = MapLocationService.shared
    @Environment(\.isLuminanceReduced) private var dimmed
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(model: MapCameraModel, overlays: MapOverlays, interactive: Bool = true, selected: Binding<String?> = .constant(nil),
         onLongPress: (() -> Void)? = nil) {
        _model = State(initialValue: model)
        self.overlays = overlays
        self.interactive = interactive
        _selected = selected
        self.onLongPress = onLongPress
    }

    var body: some View {
        inputs
            .onAppear(perform: appeared)
            .onDisappear(perform: location.stop)
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { location.start() } else { location.stop() }
            }
            .onChange(of: location.fix) { _, fix in
                if let fix { model.follow(fix.coordinates) }
            }
            .onChange(of: model.camera) { requestTiles() }
            .onChange(of: model.isMoving) { _, moving in
                requestTiles()
                #if DEBUG
                if !moving, MapFrameStats.enabled { MapFrameStats.flush() }
                #endif
            }
            .onChange(of: model.crown) { _, crown in model.crownChanged(crown) }
            .onChange(of: tiles.status) { requestTiles() }
    }

    @ViewBuilder
    private var inputs: some View {
        if interactive {
            sized
                .overlay { pinElements }
                .modifier(CrownZoomModifier(model: model, enabled: !dimmed))
                .gesture(drag)
                .gesture(taps)
                .simultaneousGesture(LongPressGesture(minimumDuration: 0.6).onEnded { _ in onLongPress?() }, isEnabled: onLongPress != nil)
        } else {
            sized
        }
    }

    private var sized: some View {
        timeline
            .accessibilityElement(children: .contain)
            .onGeometryChange(for: CGSize.self, of: \.size) { size in
                model.viewport = size
                requestTiles()
            }
    }

    /// Frames only while something moves; a still map draws nothing. Always On redraws once a minute.
    @ViewBuilder
    private var timeline: some View {
        if dimmed {
            TimelineView(.everyMinute) { canvas(at: $0.date) }
        } else {
            TimelineView(.animation(paused: model.animation == nil && !tiles.isFading)) { canvas(at: $0.date) }
        }
    }

    private func canvas(at date: Date) -> some View {
        let _ = tiles.revision
        let frame = MapCanvasRenderer.Frame(camera: model.camera(at: date), size: .zero, date: date, dimmed: dimmed, fix: location.fix,
                                            heading: location.heading, selected: selected, accent: .accentColor)
        return Canvas(rendersAsynchronously: false) { context, size in
            var frame = frame
            frame.size = size
            #if DEBUG
            let start = CFAbsoluteTimeGetCurrent()
            MapCanvasRenderer.draw(context, frame: frame, tiles: tiles, overlays: overlays)
            if MapFrameStats.enabled, interactive { MapFrameStats.record(drawSeconds: CFAbsoluteTimeGetCurrent() - start) }
            #else
            MapCanvasRenderer.draw(context, frame: frame, tiles: tiles, overlays: overlays)
            #endif
        }
        .accessibilityLabel(MapAccessibility.label(camera: model.camera, centredOn: centreName))
        .accessibilityIdentifier("map")
        .accessibilityAddTraits(.allowsDirectInteraction)
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: model.zoom(by: 1)
            case .decrement: model.zoom(by: -1)
            @unknown default: break
            }
        }
    }

    /// Pins as their own elements for VoiceOver, nearest the centre first.
    private var pinElements: some View {
        let centre = model.camera.center
        let sorted = overlays.pins.sorted { $0.coordinates.meters(to: centre) < $1.coordinates.meters(to: centre) }
        return ZStack(alignment: .topLeading) {
            ForEach(Array(sorted.enumerated()), id: \.element.id) { index, pin in
                let point = model.camera.point(for: pin.coordinates, in: model.viewport)
                Color.clear
                    .frame(width: MapPin.hitTarget, height: MapPin.hitTarget)
                    .position(point)
                    .accessibilityElement()
                    .accessibilityLabel(MapAccessibility.pin(pin, from: location.fix?.coordinates))
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { selected = pin.id }
                    .accessibilitySortPriority(Double(sorted.count - index))
                    .allowsHitTesting(false)
            }
        }
    }

    private var centreName: String? {
        if model.following { return t("myLocation.title") }
        return overlays.pins.first { $0.id == selected }?.name ?? overlays.pins.first?.name
    }

    private var drag: some Gesture {
        DragGesture(minimumDistance: 4)
            .onChanged { model.dragChanged($0.translation) }
            .onEnded { model.dragEnded($0.velocity, reduceMotion: reduceMotion) }
    }

    private var taps: some Gesture {
        SpatialTapGesture(count: 2)
            .onEnded { model.doubleTap(at: $0.location, reduceMotion: reduceMotion) }
            .exclusively(before: SpatialTapGesture(count: 1).onEnded { tap in
                selected = MapCanvasRenderer.pin(at: tap.location, camera: model.camera, size: model.viewport, pins: overlays.pins)?.id
            })
    }

    private func appeared() {
        #if DEBUG
        if MapFrameStats.autopan, interactive { Task { await MapFrameStats.runAutopan(model) } }
        #endif
        tiles.prepare()
        location.start()
        if let fix = location.fix { model.follow(fix.coordinates) }
        requestTiles()
    }

    /// Tiles for where the camera will rest; none mid-zoom, so a quick turn loads only the level it lands on.
    private func requestTiles() {
        guard !model.isZooming, model.viewport.width > 0 else { return }
        tiles.cameraChanged(model.restingCamera, viewport: model.viewport, still: !model.isMoving)
    }
}

/// The Crown zooms the map, continuously; the system's detent haptics mark the ends of the range.
private struct CrownZoomModifier: ViewModifier {
    @Bindable var model: MapCameraModel
    let enabled: Bool

    func body(content: Content) -> some View {
        if enabled {
            content
                .focusable()
                .digitalCrownRotation($model.crown, from: model.crownZoom.crownRange.lowerBound, through: model.crownZoom.crownRange.upperBound,
                                      by: nil, sensitivity: .low, isContinuous: false, isHapticFeedbackEnabled: true)
                .digitalCrownAccessory(.hidden)
        } else {
            content
        }
    }
}
