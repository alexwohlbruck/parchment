@preconcurrency import MapLibre
import ParchmentKit
import UIKit

/// How the map's context menu opens (`emitContextMenu`): a still one-finger press of 0.5 s drops the pin and opens the
/// card, a secondary click opens the menu at the pointer, and VoiceOver's Drop a pin opens the card at the map's centre.
@MainActor
final class ContextMenuGestures: NSObject, UIEditMenuInteractionDelegate {
    let press = UILongPressGestureRecognizer()
    private let click = UITapGestureRecognizer()
    private lazy var menu = UIEditMenuInteraction(delegate: self)
    private let haptic = UIImpactFeedbackGenerator(style: .medium)
    private let store: MapContextMenuStore
    private weak var mapView: MLNMapView?
    private static let dismissSettle: Duration = .milliseconds(600)

    init(mapView: MLNMapView, delegate: UIGestureRecognizerDelegate, store: MapContextMenuStore = .shared) {
        self.mapView = mapView
        self.store = store
        super.init()

        press.addTarget(self, action: #selector(pressed(_:)))
        press.minimumPressDuration = 0.5
        press.allowableMovement = 10
        press.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.direct.rawValue)]
        press.delegate = delegate
        mapView.addGestureRecognizer(press)

        click.addTarget(self, action: #selector(clicked(_:)))
        click.buttonMaskRequired = .secondary
        click.allowedTouchTypes = [NSNumber(value: UITouch.TouchType.indirectPointer.rawValue)]
        mapView.addGestureRecognizer(click)
        mapView.addInteraction(menu)

        let drop = UIAccessibilityCustomAction(name: String(localized: "map.contextMenu.dropPin")) { [weak self] _ in
            self?.dropAtCentre() ?? false
        }
        mapView.accessibilityCustomActions = (mapView.accessibilityCustomActions ?? []) + [drop]
        store.onChange = { [weak self] in self?.menu.reloadVisibleMenu() }
        haptic.prepare()
    }

    @objc private func pressed(_ recognizer: UILongPressGestureRecognizer) {
        guard recognizer.state == .began, let mapView else { return }
        let point = recognizer.location(in: mapView)
        guard Router.shared.route.container != .immersive else { return }
        haptic.impactOccurred()
        haptic.prepare()
        store.open(at: coordinate(point, in: mapView), screenPoint: point, presentation: .card)
    }

    @objc private func clicked(_ recognizer: UITapGestureRecognizer) {
        guard let mapView else { return }
        let point = recognizer.location(in: mapView)
        store.open(at: coordinate(point, in: mapView), screenPoint: point, presentation: .pointer)
        guard store.spot != nil else { return }
        menu.presentEditMenu(with: UIEditMenuConfiguration(identifier: nil, sourcePoint: point))
    }

    private func dropAtCentre() -> Bool {
        guard let mapView else { return false }
        let inset = mapView.contentInset
        let point = CGPoint(x: mapView.bounds.midX, y: (inset.top + mapView.bounds.height - inset.bottom) / 2)
        store.open(at: coordinate(point, in: mapView), screenPoint: point, presentation: .card)
        return store.spot != nil
    }

    private func coordinate(_ point: CGPoint, in mapView: MLNMapView) -> Coordinates {
        let c = mapView.convert(point, toCoordinateFrom: mapView)
        return Coordinates(lat: c.latitude, lng: c.longitude)
    }

    // MARK: Pointer menu

    func editMenuInteraction(_ interaction: UIEditMenuInteraction, menuFor configuration: UIEditMenuConfiguration,
                             suggestedActions: [UIMenuElement]) -> UIMenu? {
        UIMenu(children: store.sections.map { section in
            UIMenu(options: .displayInline, children: section.compactMap(element))
        })
    }

    func editMenuInteraction(_ interaction: UIEditMenuInteraction, willDismissMenuFor configuration: UIEditMenuConfiguration,
                             animator: any UIEditMenuInteractionAnimating) {
        guard let point = store.spot?.point else { return }
        Task { [store] in
            try? await Task.sleep(for: Self.dismissSettle)
            if store.presentation == .pointer, store.spot?.point == point { store.close() }
        }
    }

    private func element(_ item: ContextMenuItem) -> UIMenuElement? {
        let store = store
        switch item {
        case .place(let label):
            return UIAction(title: label, image: UIImage(systemName: "mappin")) { _ in store.openPlace() }
        case .loading:
            return UIAction(title: String(localized: "map.contextMenu.loadingAddress"), attributes: .disabled) { _ in }
        case .coordinates(let label):
            return UIAction(title: label, image: UIImage(systemName: "location")) { _ in store.openCoordinates() }
        case .planRouteFrom:
            return UIAction(title: String(localized: "directions.planRouteFromHere"), image: UIImage(systemName: "arrow.turn.up.left")) { _ in store.planRouteFrom() }
        case .directionsHere:
            return UIAction(title: String(localized: "directions.directionsHere"), image: UIImage(systemName: "arrow.turn.up.right")) { _ in store.directionsHere() }
        case .addStop:
            return UIAction(title: String(localized: "directions.addStop"), image: UIImage(systemName: "plus")) { _ in store.addStop() }
        case .addNote:
            return UIAction(title: String(localized: "notes.addNote"), image: UIImage(systemName: "text.bubble")) { _ in store.addNote() }
        case .measure(let adding):
            return UIMenu(title: String(localized: "map.contextMenu.measure"), image: UIImage(systemName: "ruler"), children: [
                UIAction(title: String(localized: adding ? "measure.addMeasurement" : "measure.distance"), image: UIImage(systemName: "ruler")) { _ in store.measureDistance() },
                UIAction(title: String(localized: "measure.circle"), image: UIImage(systemName: "smallcircle.filled.circle")) { _ in store.measureCircle() },
                UIAction(title: String(localized: "isochrone.title"), image: UIImage(systemName: "dot.radiowaves.left.and.right")) { _ in store.travelTime() },
            ])
        case .copy(let copies):
            return UIMenu(title: String(localized: "map.contextMenu.copyLocation"), image: UIImage(systemName: "doc.on.doc"),
                          children: copies.map { copy in UIAction(title: copy.label) { _ in store.copy(copy) } })
        case .viewIn(let services):
            return UIMenu(title: String(localized: "map.contextMenu.viewIn"), image: UIImage(systemName: "arrow.up.forward.app"),
                          children: services.map { service in
                              UIAction(title: service.name, image: Self.glyph(service)) { _ in
                                  if let url = store.url(service) { UIApplication.shared.open(url) }
                              }
                          })
        case .edit(let editors):
            let add = UIAction(title: String(localized: "quickEdit.addPlace"), image: UIImage(systemName: "mappin.and.ellipse")) { _ in store.addPlace() }
            return UIMenu(title: String(localized: "map.contextMenu.edit"), image: UIImage(systemName: "pencil"), children: [
                UIMenu(options: .displayInline, children: [add]),
                UIMenu(options: .displayInline, children: editors.map { editor in
                    UIAction(title: editor.name) { _ in if let url = store.url(editor) { UIApplication.shared.open(url) } }
                }),
            ])
        }
    }

    private static func glyph(_ service: ExternalMapService) -> UIImage? {
        switch service {
        case .osm: UIImage(named: "brand-openstreetmap")
        case .google: UIImage(named: "brand-googlemaps")
        case .apple: UIImage(named: "brand-apple")
        case .yandex, .twoGis: UIImage(systemName: "map")
        }
    }
}
