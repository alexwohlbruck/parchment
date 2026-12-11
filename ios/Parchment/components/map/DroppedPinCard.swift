import SwiftUI
import ParchmentKit

/// Apple Maps' Dropped Pin card for the map's long press (`ContextMenu.vue` on a phone): the spot as the title, the
/// directions actions as large buttons, then its location, Copy location, View in and Edit map.
struct DroppedPinCard: View {
    private static let inset: CGFloat = 16

    @Environment(MapContextMenuStore.self) private var store
    @State private var height: CGFloat = 320
    @State private var browser: BrowserPage?
    @Environment(\.openURL) private var openURL
    @AccessibilityFocusState private var titleFocused: Bool

    var body: some View {
        let sections = store.sections
        VStack(alignment: .leading, spacing: 20) {
            title(sections.first ?? [])
            actions(sections.count > 1 ? sections[1] : [])
            list(sections)
        }
        .padding(.horizontal, Self.inset)
        .padding(.top, 20)
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        .frame(maxHeight: .infinity, alignment: .top)
        .presentationDetents([.height(height), .medium])
        .presentationBackgroundInteraction(.enabled)
        .presentationDragIndicator(.visible)
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
        .onAppear { titleFocused = true }
    }

    // MARK: Title

    @ViewBuilder
    private func title(_ spot: [ContextMenuItem]) -> some View {
        HStack(alignment: .center, spacing: 12) {
            if let label = spot.lazy.compactMap({ if case .place(let l) = $0 { l } else { nil } }).first {
                Button { store.openPlace() } label: {
                    HStack(spacing: 10) {
                        icon
                        Text(verbatim: label).font(.title2.bold()).foregroundStyle(.primary).lineLimit(2)
                        Image(systemName: "chevron.right").font(.headline).foregroundStyle(.tertiary)
                    }
                    .multilineTextAlignment(.leading)
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(.isHeader)
                .accessibilityFocused($titleFocused)
            } else if spot.contains(.loading) {
                Text("map.contextMenu.loadingAddress").font(.title2.bold())
                    .redacted(reason: .placeholder)
                    .accessibilityFocused($titleFocused)
            } else {
                Text(verbatim: store.spot.map { ContextMenuItems.coordinatesLabel($0.point) } ?? "")
                    .font(.title2.bold().monospacedDigit())
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityFocused($titleFocused)
            }
            Spacer(minLength: 0)
            Button(role: .close) { store.close() } label: {
                Image(systemName: "xmark").scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
            }
            .buttonStyle(.glass)
            .buttonBorderShape(.circle)
            .controlSize(.large)
            .frame(width: SheetCloseButton.size, height: SheetCloseButton.size)
        }
        .frame(minHeight: SheetCloseButton.size)
    }

    @ViewBuilder
    private var icon: some View {
        if let place = store.place {
            PlaceCategoryIcon(place: place)
        } else {
            ItemIcon("MapPin", iconPack: .lucide, size: .xs, variant: .solid, customColor: "#2563eb", shape: .circle)
        }
    }

    // MARK: Actions

    private func actions(_ items: [ContextMenuItem]) -> some View {
        HStack(spacing: 10) {
            ForEach(Array(items.filter(Self.isAction).sorted { $0 == .directionsHere && $1 != .directionsHere }.enumerated()), id: \.offset) { _, item in
                switch item {
                case .directionsHere: action("directions.directionsHere", "arrow.turn.up.right", prominent: true) { store.directionsHere() }
                case .planRouteFrom: action("directions.planRouteFromHere", "arrow.turn.up.left", prominent: false) { store.planRouteFrom() }
                case .addStop: action("directions.addStop", "plus", prominent: true) { store.addStop() }
                default: EmptyView()
                }
            }
        }
        .environment(\.layoutDirection, .leftToRight)
    }

    private static func isAction(_ item: ContextMenuItem) -> Bool {
        switch item {
        case .measure, .addNote: false
        default: true
        }
    }

    @ViewBuilder
    private func action(_ label: LocalizedStringKey, _ symbol: String, prominent: Bool, run: @escaping () -> Void) -> some View {
        let content = VStack(spacing: 2) {
            Image(systemName: symbol).scaledFont(17, weight: .semibold, relativeTo: .body, cap: .xxxLarge)
            Text(label).font(.caption.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, minHeight: 50)
        if prominent {
            Button(action: run) { content }.buttonStyle(.borderedProminent).buttonBorderShape(.roundedRectangle(radius: 14))
        } else {
            Button(action: run) { content }.buttonStyle(.bordered).buttonBorderShape(.roundedRectangle(radius: 14))
        }
    }

    // MARK: List

    @ViewBuilder
    private func list(_ sections: [[ContextMenuItem]]) -> some View {
        let showsCoordinates = sections.first?.contains { if case .place = $0 { true } else { false } } == true
        let rows = (showsCoordinates ? sections.first?.filter { if case .coordinates = $0 { true } else { false } } ?? [] : [])
            + (sections.count > 2 ? sections[1].filter { !Self.isAction($0) } : [])
            + (sections.last ?? [])
        VStack(spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { index, item in
                if index > 0 { Divider().padding(.leading, 52) }
                row(item)
            }
        }
        .tint(.primary)
        .menuOrder(.fixed)
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 26))
    }

    @ViewBuilder
    private func row(_ item: ContextMenuItem) -> some View {
        switch item {
        case .coordinates(let label):
            Button { store.openCoordinates() } label: {
                rowLabel(Text(verbatim: label).monospacedDigit(), symbol: "location")
            }
            .accessibilityLabel(Text(verbatim: label))
        case .addNote:
            Button { store.addNote() } label: { rowLabel(Text("notes.addNote"), symbol: "text.bubble") }
        case .measure(let adding):
            Menu {
                Button { store.measureDistance() } label: { Label(adding ? "measure.addMeasurement" : "measure.distance", systemImage: "ruler") }
                Button { store.measureCircle() } label: { Label("measure.circle", systemImage: "smallcircle.filled.circle") }
                Button { store.travelTime() } label: { Label("isochrone.title", systemImage: "dot.radiowaves.left.and.right") }
            } label: {
                rowLabel(Text("map.contextMenu.measure"), symbol: "ruler", menu: true)
            }
        case .copy(let copies):
            Menu {
                ForEach(Array(copies.enumerated()), id: \.offset) { _, copy in
                    Button { store.copy(copy) } label: { Text(verbatim: copy.label) }
                }
            } label: {
                rowLabel(Text("map.contextMenu.copyLocation"), symbol: "doc.on.doc", menu: true)
            }
        case .viewIn(let services):
            Menu {
                ForEach(services, id: \.self) { service in
                    Button { if let url = store.url(service) { openURL(url) } } label: {
                        Label { Text(verbatim: service.name) } icon: { Self.glyph(service) }
                    }
                }
            } label: {
                rowLabel(Text("map.contextMenu.viewIn"), symbol: "arrow.up.forward.app", menu: true)
            }
        case .edit(let editors):
            Menu {
                Button { store.addPlace() } label: { Label("quickEdit.addPlace", systemImage: "mappin.and.ellipse") }
                Divider()
                ForEach(editors, id: \.self) { editor in
                    Button(editor.name) { browser = store.url(editor).map(BrowserPage.init(url:)) }
                }
            } label: {
                rowLabel(Text("map.contextMenu.edit"), symbol: "pencil", menu: true)
            }
        default:
            EmptyView()
        }
    }

    private func rowLabel(_ text: Text, symbol: String, menu: Bool = false) -> some View {
        HStack(spacing: 14) {
            Image(systemName: symbol).scaledFont(17, relativeTo: .body).foregroundStyle(Theme.primary).frame(width: 24)
            text.foregroundStyle(.primary).frame(maxWidth: .infinity, alignment: .leading)
            if menu { Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary) }
        }
        .padding(.horizontal, 14)
        .frame(minHeight: 44)
        .contentShape(.rect)
    }

    @ViewBuilder
    static func glyph(_ service: ExternalMapService) -> some View {
        switch service {
        case .osm: Image("brand-openstreetmap").renderingMode(.template).foregroundStyle(Color(red: 0x7E / 255, green: 0xBC / 255, blue: 0x6F / 255))
        case .google: Image("brand-googlemaps").renderingMode(.template).foregroundStyle(Color(red: 0x42 / 255, green: 0x85 / 255, blue: 0xF4 / 255))
        case .apple: Image("brand-apple").renderingMode(.template).foregroundStyle(.primary)
        case .yandex, .twoGis: Image(systemName: "map")
        }
    }
}

extension View {
    /// The Dropped Pin card over whichever sheet is on top.
    func droppedPinCard(when presenting: Bool = true) -> some View {
        modifier(DroppedPinCardSheet(presenting: presenting))
    }
}

private struct DroppedPinCardSheet: ViewModifier {
    let presenting: Bool
    @Environment(MapContextMenuStore.self) private var store

    func body(content: Content) -> some View {
        content.sheet(isPresented: Binding(
            get: { presenting && store.isCardShown },
            set: { if !$0 { store.close() } }
        )) {
            DroppedPinCard()
        }
    }
}
