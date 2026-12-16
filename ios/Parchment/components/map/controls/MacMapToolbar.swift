#if targetEnvironment(macCatalyst)
import ParchmentKit
import SwiftUI
import UIKit

/// The map window's toolbar, as Maps on Mac lays it out: the sidebar toggle over the sidebar, the weather where the map
/// starts, and the map's controls and the account at the trailing end. The window owns it outright: a SwiftUI toolbar
/// is bridged from whichever navigation bar is frontmost, so opening a page used to replace these items with its own.
@MainActor
final class MacMapToolbar: NSObject, NSToolbarDelegate, UIPopoverPresentationControllerDelegate {
    let toolbar = NSToolbar(identifier: "map")

    private let scope: WindowScope
    /// The map's window, which popovers present from; the scene also holds the banner overlay's window.
    weak var window: UIWindow?
    private var state: State?
    private var items: [NSToolbarItem.Identifier: NSToolbarItem] = [:]
    private var dark = false
    private weak var layerSelector: UIViewController?

    init(scope: WindowScope) {
        self.scope = scope
        super.init()
        toolbar.delegate = self
        toolbar.displayMode = .iconOnly
        toolbar.allowsUserCustomization = false
        observe()
    }

    /// The window's appearance, which the drawn weather and avatar items are rendered for.
    func appearanceChanged(dark: Bool) {
        guard dark != self.dark else { return }
        self.dark = dark
        state = nil
        observe()
    }

    // MARK: State

    private struct State: Equatable {
        var following: Bool
        var flat: Bool
        var streetViewAvailable: Bool
        var streetViewOn: Bool
        var showsZoom: Bool
        var weather: WeatherData?
        var imperial: Bool
        var userId: String?
        var picture: ObjectIdentifier?
        var reminderDue: Bool
        var layersOpen: Bool
        var sidebarShown: Bool
    }

    private func read() -> State {
        let map = scope.map
        let layers = LayersStore.shared
        let settings = MapSettingsStore.shared
        let weather = WeatherStore.shared
        return State(
            following: map.isFollowingUser,
            flat: map.pitch < 1,
            streetViewAvailable: StreetViewStore.hasCoverage(layers),
            streetViewOn: StreetViewStore.coverageVisible(layers),
            showsZoom: settings.showsZoomControl(.wide),
            weather: settings.weatherControl == .always && !weather.loading ? weather.weather : nil,
            imperial: AppStore.shared.unitSystem == .imperial,
            userId: AuthStore.shared.me?.id,
            picture: AuthStore.shared.picture.map(ObjectIdentifier.init),
            reminderDue: IdentityStore.shared.isReminderDue,
            layersOpen: map.isLayerSelectorOpen,
            sidebarShown: scope.commands.isCardRaised
        )
    }

    private func observe() {
        let next = withObservationTracking { read() } onChange: { [weak self] in
            Task { @MainActor in self?.observe() }
        }
        apply(next)
    }

    private func apply(_ next: State) {
        let previous = state
        state = next
        guard previous != next else { return }
        if previous.map(identifiers) != identifiers(next) {
            rebuild()
        } else {
            refreshItems()
        }
        if next.layersOpen != (layerSelector != nil) { next.layersOpen ? presentLayers() : layerSelector?.dismiss(animated: true) }
    }

    // MARK: Items

    private func identifiers(_ state: State) -> [NSToolbarItem.Identifier] {
        var ids: [NSToolbarItem.Identifier] = [.sidebar, .primarySidebarTrackingSeparatorItemIdentifier]
        if state.weather != nil { ids.append(.weather) }
        ids += [.flexibleSpace, .locate, .space, .pitch]
        if state.showsZoom { ids += [.space, .zoom] }
        ids += [.space, state.streetViewAvailable ? .streetViewAndLayers : .layers, .space, .account]
        return ids
    }

    func toolbarDefaultItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] {
        state.map(identifiers) ?? []
    }

    func toolbarAllowedItemIdentifiers(_ toolbar: NSToolbar) -> [NSToolbarItem.Identifier] {
        toolbarDefaultItemIdentifiers(toolbar)
    }

    func toolbar(_ toolbar: NSToolbar, itemForItemIdentifier id: NSToolbarItem.Identifier,
                 willBeInsertedIntoToolbar flag: Bool) -> NSToolbarItem? {
        let item = makeItem(id)
        items[id] = item
        if let item { configure(item) }
        return item
    }

    private func rebuild() {
        while !toolbar.items.isEmpty { toolbar.removeItem(at: 0) }
        items = [:]
        for (index, id) in toolbarDefaultItemIdentifiers(toolbar).enumerated() {
            toolbar.insertItem(withItemIdentifier: id, at: index)
        }
    }

    private func refreshItems() {
        for (_, item) in items { configure(item) }
    }

    private func makeItem(_ id: NSToolbarItem.Identifier) -> NSToolbarItem? {
        switch id {
        case .sidebar, .locate, .pitch, .layers, .weather:
            let item = NSToolbarItem(itemIdentifier: id)
            item.target = self
            item.action = #selector(press(_:))
            return item
        case .zoom:
            return NSToolbarItemGroup(itemIdentifier: id, images: [symbol("minus"), symbol("plus")], selectionMode: .momentary,
                                      labels: [t("map.controls.zoomOut"), t("map.controls.zoomIn")], target: self,
                                      action: #selector(zoom(_:)))
        case .streetViewAndLayers:
            return NSToolbarItemGroup(itemIdentifier: id, images: [symbol("binoculars"), symbol("square.3.layers.3d")],
                                      selectionMode: .momentary,
                                      labels: [t("settings.mapSettings.controls.streetView"), t("layers.title")], target: self,
                                      action: #selector(streetViewOrLayers(_:)))
        case .account:
            let item = NSMenuToolbarItem(itemIdentifier: id)
            item.showsIndicator = false
            item.isBordered = false
            item.itemMenu = UIMenu(children: [UIDeferredMenuElement.uncached { [weak self] done in
                done(self?.accountMenu() ?? [])
            }])
            return item
        default:
            return nil
        }
    }

    /// Sets each item's image, label and tooltip from the current state.
    private func configure(_ item: NSToolbarItem) {
        guard let state else { return }
        switch item.itemIdentifier {
        case .sidebar:
            set(item, image: symbol("sidebar.left"), label: t(state.sidebarShown ? "map.controls.hideSidebar" : "map.controls.showSidebar"))
        case .locate:
            set(item, image: symbol(state.following ? "location.fill" : "location"), label: t("map.controls.locate"))
        case .pitch:
            set(item, image: symbol(state.flat ? "view.3d" : "view.2d"),
                label: t(state.flat ? "map.controls.tilt3d" : "map.controls.flatten"))
        case .layers:
            set(item, image: symbol("square.3.layers.3d"), label: t("layers.title"))
        case .streetViewAndLayers:
            (item as? NSToolbarItemGroup)?.subitems.first?.image = symbol(state.streetViewOn ? "binoculars.fill" : "binoculars")
        case .weather:
            guard let weather = state.weather else { return }
            set(item, image: weatherImage(weather), label: WeatherControl.tooltip(weather, imperial: state.imperial))
            item.title = WeatherUnits.degrees(weather.temperature, imperial: state.imperial)
        case .account:
            item.image = avatarImage(reminderDue: state.reminderDue)
            item.label = t("settings.account.title")
            item.toolTip = item.label
        default:
            break
        }
    }

    private func set(_ item: NSToolbarItem, image: UIImage?, label: String) {
        item.image = image
        item.label = label
        item.toolTip = label
    }

    private func symbol(_ name: String) -> UIImage {
        UIImage(systemName: name) ?? UIImage()
    }

    // MARK: Drawn items

    /// The condition in full colour, as Weather and Maps draw it; a toolbar tints a symbol image in one colour.
    private func weatherImage(_ weather: WeatherData) -> UIImage? {
        let glyph = WeatherGlyph.of(condition: weather.condition, description: weather.conditionDescription, icon: weather.conditionIcon)
        return render(Image(systemName: glyph.symbol).symbolRenderingMode(.multicolor).font(.system(size: 17, weight: .medium)))
    }

    private func avatarImage(reminderDue: Bool) -> UIImage? {
        let size: CGFloat = 28
        let auth = AuthStore.shared
        return render(ZStack(alignment: .topTrailing) {
            if let me = auth.me {
                Avatar(image: auth.picture, initials: me.initials, size: size)
            } else {
                Image(systemName: "person.crop.circle.fill")
                    .resizable()
                    .symbolRenderingMode(.hierarchical)
                    .foregroundStyle(.secondary)
                    .frame(width: size, height: size)
            }
            if reminderDue { Circle().fill(.red).frame(width: 8, height: 8) }
        })
    }

    private func render(_ content: some View) -> UIImage? {
        let renderer = ImageRenderer(content: content.environment(\.colorScheme, dark ? .dark : .light))
        renderer.scale = scope.scene?.traitCollection.displayScale ?? 2
        return renderer.uiImage?.withRenderingMode(.alwaysOriginal)
    }

    // MARK: Actions

    @objc private func press(_ item: NSToolbarItem) {
        let map = scope.map
        switch item.itemIdentifier {
        case .sidebar: scope.commands.requestCardToggle()
        case .locate: map.locate()
        case .pitch: map.tilt(to: map.pitch < 1 ? PitchControl.tilted : 0)
        case .layers: map.isLayerSelectorOpen = true
        case .weather: presentWeather(from: item)
        default: break
        }
    }

    @objc private func zoom(_ group: NSToolbarItemGroup) {
        scope.map.zoom(by: group.selectedIndex == 0 ? -1 : 1)
    }

    @objc private func streetViewOrLayers(_ group: NSToolbarItemGroup) {
        if group.selectedIndex == 0 {
            let layers = LayersStore.shared
            layers.setGroupVisible(StreetViewStore.groupId, !StreetViewStore.coverageVisible(layers))
        } else {
            scope.map.isLayerSelectorOpen = true
        }
    }

    private func accountMenu() -> [UIMenuElement] {
        AccountMenuItems.menuElements(AccountMenuItems.sections(
            router: scope.router,
            onRecoveryWords: { [weak self] in self?.presentSheet(RecoveryWordsSheet(mode: .view)) },
            onFeedback: { [weak self] in self?.presentSheet(FeedbackSheet()) },
            onSignOut: { [weak self] in self?.scope.commands.confirmingSignOut = true }
        ))
    }

    // MARK: Presentation

    private var presenter: UIViewController? {
        var top = window?.rootViewController
        while let presented = top?.presentedViewController { top = presented }
        return top
    }

    private func presentLayers() {
        // A segment anchors the popover to the layers button itself rather than the middle of its pair.
        guard let item = (items[.streetViewAndLayers] as? NSToolbarItemGroup)?.subitems.last ?? items[.layers] else { return }
        let host = popover(LayerSelector(), from: item, size: CGSize(width: 400, height: 640))
        layerSelector = host
    }

    private func presentWeather(from item: NSToolbarItem) {
        guard let weather = state?.weather else { return }
        _ = popover(WeatherDetailsSheet(weather: weather), from: item, size: CGSize(width: 380, height: 560))
    }

    private func popover(_ view: some View, from item: NSToolbarItem, size: CGSize) -> UIViewController {
        let host = UIHostingController(rootView: view.windowScope(scope))
        host.modalPresentationStyle = .popover
        host.preferredContentSize = size
        host.popoverPresentationController?.sourceItem = item
        host.popoverPresentationController?.delegate = self
        presenter?.present(host, animated: true)
        return host
    }

    private func presentSheet(_ view: some View) {
        let host = UIHostingController(rootView: view.windowScope(scope))
        host.modalPresentationStyle = .formSheet
        presenter?.present(host, animated: true)
    }

    nonisolated func presentationControllerDidDismiss(_ controller: UIPresentationController) {
        MainActor.assumeIsolated {
            if controller.presentedViewController === layerSelector { scope.map.isLayerSelectorOpen = false }
        }
    }
}

private extension NSToolbarItem.Identifier {
    static let sidebar = Self("sidebar")
    static let weather = Self("weather")
    static let locate = Self("locate")
    static let pitch = Self("pitch")
    static let zoom = Self("zoom")
    static let layers = Self("layers")
    static let streetViewAndLayers = Self("streetViewAndLayers")
    static let account = Self("account")
}
#endif
