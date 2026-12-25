@preconcurrency import MapLibre
import Observation
import ParchmentKit
import UIKit

/// `notes-layer.service.ts` as annotation views: one disc per OSM note in view while the OSM Notes layer is on, fetched
/// a tile at a time as the camera settles. Tapping one opens the note.
@MainActor
final class NoteMarkers {
    private weak var mapView: MLNMapView?
    private var annotations: [Int: NoteAnnotation] = [:]
    private var visible = false
    private var loading: Task<Void, Never>?

    func attach(to mapView: MLNMapView) {
        guard self.mapView !== mapView else { return }
        self.mapView = mapView
        observe()
    }

    func view(for annotation: MLNAnnotation) -> MLNAnnotationView? {
        guard let annotation = annotation as? NoteAnnotation else { return nil }
        let view = NoteMarkerView(annotation: annotation)
        view.show(annotation.note)
        return view
    }

    func tap(at point: CGPoint) -> Bool {
        guard let mapView else { return false }
        for annotation in annotations.values {
            guard let view = mapView.view(for: annotation), view.frame.insetBy(dx: -10, dy: -10).contains(point) else { continue }
            Router.shared.push(.note(id: String(annotation.note.id)))
            return true
        }
        return false
    }

    func cameraDidRest() {
        guard visible else { return }
        load()
    }

    private func observe() {
        let (shown, notes) = withObservationTracking {
            _ = (BlocksStore.shared.blocks, BlocksStore.shared.reported)
            return (LayersStore.shared.isNotesLayerVisible, NotesStore.shared.cache.notes)
        } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        let turnedOn = shown && !visible
        visible = shown
        if !shown { return apply([]) }
        if turnedOn { load() } else { refresh(from: notes) }
    }

    private func load() {
        loading?.cancel()
        loading = Task { [weak self] in
            guard let self, let bbox = self.bbox else { return }
            let notes = await NotesService.shared.notes(in: bbox)
            guard !Task.isCancelled, self.visible else { return }
            self.apply(notes ?? [])
        }
    }

    /// A note changed in place (a comment, a resolve, a report) redraws without a fetch.
    private func refresh(from notes: [Int: OsmNote]) {
        guard let bbox else { return }
        apply(bbox.area > NoteTiles.maxArea ? [] : notes.values.filter {
            bbox.contains(lat: $0.lat, lng: $0.lng) && !BlocksStore.shared.isHidden(.note($0))
        })
    }

    private var bbox: NoteTiles.Bbox? {
        guard let bounds = mapView?.visibleCoordinateBounds else { return nil }
        return NoteTiles.Bbox(west: bounds.sw.longitude, south: bounds.sw.latitude, east: bounds.ne.longitude, north: bounds.ne.latitude)
    }

    private func apply(_ notes: [OsmNote]) {
        guard let mapView else { return }
        let keep = Set(notes.map(\.id))
        for (id, annotation) in annotations where !keep.contains(id) {
            mapView.removeAnnotation(annotation)
            annotations[id] = nil
        }
        for note in notes {
            if let annotation = annotations[note.id] {
                guard annotation.note != note else { continue }
                annotation.note = note
                (mapView.view(for: annotation) as? NoteMarkerView)?.show(note)
            } else {
                let annotation = NoteAnnotation(note: note)
                annotation.coordinate = CLLocationCoordinate2D(latitude: note.lat, longitude: note.lng)
                annotations[note.id] = annotation
                mapView.addAnnotation(annotation)
            }
        }
    }
}

nonisolated final class NoteAnnotation: MLNPointAnnotation, @unchecked Sendable {
    var note: OsmNote

    init(note: OsmNote) {
        self.note = note
        super.init()
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }
}

/// `NoteMarker.vue`: a 22 pt accent disc with a white ring and a speech bubble, and a green check once resolved.
final class NoteMarkerView: MLNAnnotationView {
    private static let size: CGFloat = 22

    private let disc = UIView()
    private let glyph = UILabel()
    private let check = UIImageView()

    init(annotation: NoteAnnotation) {
        super.init(annotation: annotation, reuseIdentifier: nil)
        let side = Self.size
        frame = CGRect(x: 0, y: 0, width: side, height: side)
        isUserInteractionEnabled = false
        isAccessibilityElement = true
        accessibilityTraits = .button
        disc.frame = bounds
        disc.layer.cornerRadius = side / 2
        disc.layer.borderWidth = 1.5
        layer.shadowColor = UIColor.black.cgColor
        layer.shadowOpacity = 0.25
        layer.shadowRadius = 3
        layer.shadowOffset = CGSize(width: 0, height: 1)
        glyph.frame = disc.bounds
        glyph.textAlignment = .center
        glyph.font = UIFont(name: LucideIcon.fontName, size: 12)
        glyph.textColor = .white
        glyph.text = LucideIcon.glyph("MessageSquare")
        disc.addSubview(glyph)
        addSubview(disc)
        check.image = UIImage(systemName: "checkmark.circle.fill",
                              withConfiguration: UIImage.SymbolConfiguration(paletteColors: [.white, .systemGreen]))
        check.frame = CGRect(x: side - 9, y: side - 9, width: 12, height: 12)
        addSubview(check)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not supported") }

    override func traitCollectionDidChange(_ previous: UITraitCollection?) {
        super.traitCollectionDidChange(previous)
        if let note = (annotation as? NoteAnnotation)?.note { show(note) }
    }

    func show(_ note: OsmNote) {
        disc.backgroundColor = Theme.primaryUIColor
        disc.layer.borderColor = (traitCollection.userInterfaceStyle == .dark ? UIColor(white: 0.05, alpha: 1) : .white).cgColor
        check.isHidden = note.status != .closed
        accessibilityLabel = t("notes.noteTitle", ["id": String(note.id)])
        accessibilityValue = t(note.status == .open ? "notes.open" : "notes.closed")
    }
}
