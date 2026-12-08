import SwiftUI

/// `PublicCanvas.vue`: a canvas someone shared by link, read-only and open without an account. Its marks and layers
/// list in the sheet, it draws under its own key with its opening camera, and the basemap's POIs still open.
struct PublicCanvasView: View {
    let route: AppRoute

    private enum Phase { case loading, loaded(SavedCanvas), gone }

    @State private var phase = Phase.loading
    @State private var inspected: (feature: CanvasInspection.Feature, at: Coordinates, source: String?)?

    private let links = PublicLinkStore.shared
    private let map = CanvasMapStore.shared

    var body: some View {
        Group {
            switch phase {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .gone:
                ContentUnavailableView {
                    Label("canvases.public.gone.title", systemImage: "link")
                } description: {
                    Text("canvases.public.gone.description")
                }
            case .loaded(let canvas):
                content(canvas)
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if case .loaded(let canvas) = phase {
                ToolbarItem(placement: .principal) { header(canvas) }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { frame(CanvasBody(canvas.body)) } label: { Label("canvases.public.recenter", systemImage: "scope") }
                }
            }
            SheetCloseRoom()
        }
        .task(id: token) { await load() }
        .onDisappear {
            map.publicCanvas = nil
            map.onPublicTap = nil
        }
    }

    private var token: String {
        if case .canvasPublic(let token) = route { return token }
        return ""
    }

    private func header(_ canvas: SavedCanvas) -> some View {
        HStack(spacing: 8) {
            ItemIcon(look: CanvasEnvelope.icon(canvas), size: .xs)
            VStack(alignment: .leading, spacing: 0) {
                Text(verbatim: CanvasEnvelope.title(canvas)).font(.headline).lineLimit(1)
                Text(verbatim: canvas.metadata.description?.nilIfEmpty ?? t("canvases.public.subtitle")).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private func content(_ canvas: SavedCanvas) -> some View {
        let body = CanvasBody(canvas.body)
        let marks = body.annotations.filter { $0.visible != false && $0.label?.nilIfEmpty != nil }
        return List {
            if let inspected {
                Section {
                    if inspected.feature.rows.isEmpty {
                        Text(verbatim: inspected.source ?? t("canvases.inspect.noDetails")).font(.subheadline).foregroundStyle(.secondary)
                    }
                    ForEach(inspected.feature.rows) { row in
                        LabeledContent { Text(verbatim: row.value.text).multilineTextAlignment(.trailing) } label: { Text(verbatim: row.label) }
                            .font(.subheadline)
                    }
                } header: {
                    HStack {
                        Text(verbatim: inspected.feature.title ?? "").font(.headline).foregroundStyle(.primary).textCase(nil)
                        Spacer()
                        Button { self.inspected = nil } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary) }
                            .buttonStyle(.borderless)
                            .accessibilityLabel(Text("canvases.inspect.close"))
                    }
                }
            }
            if !marks.isEmpty {
                Section("canvases.public.marks") {
                    ForEach(marks) { mark in
                        Button { inspect(mark) } label: {
                            HStack(spacing: 12) {
                                Image(systemName: CanvasLayerNames.symbol(mark.tool))
                                    .font(.system(size: 9, weight: .bold))
                                    .foregroundStyle(.white)
                                    .frame(width: 16, height: 16)
                                    .background(Color(uiColor: UIColor(css: CSSColor(ThemeColor.hex(mark.color ?? AnnotationStyle.defaultColor)) ?? CSSColor("#3B82F6")!)),
                                                in: .rect(cornerRadius: 4))
                                    .frame(width: 24)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(verbatim: mark.label ?? "").foregroundStyle(.primary).lineLimit(1)
                                    Text(LocalizedStringKey(stringLiteral: "canvases.toolbar.tools.\(mark.tool.rawValue)")).font(.subheadline).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            if !body.layers.isEmpty {
                Section("canvases.public.layers") {
                    ForEach(body.layers) { layer in
                        HStack(spacing: 12) {
                            Image(systemName: CanvasLayerNames.symbol(layer.kind)).foregroundStyle(.secondary).frame(width: 24)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(verbatim: CanvasLayerNames.name(layer)).lineLimit(1)
                                Text(verbatim: CanvasLayerNames.subtitle(layer)).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.plain)
        .environment(\.defaultMinListRowHeight, 44)
    }

    /// `inspectMark`: frames it and, except for words on the map, shows its callout.
    private func inspect(_ mark: CanvasAnnotation) {
        if let bounds = AnnotationFeatures.bounds(mark) { map.map?.fit(bounds) }
        guard !mark.tool.isText, mark.label?.nilIfEmpty != nil, let position = mark.positions.first else { return inspected = nil }
        inspected = (CanvasInspection.Feature(title: mark.label, rows: []), Coordinates(lat: position[1], lng: position[0]),
                     t("canvases.toolbar.tools.\(mark.tool.rawValue)"))
    }

    private func frame(_ body: CanvasBody) {
        if let camera = body.camera { map.map?.fly(to: camera) } else if let bounds = CanvasView.contentBounds(body) { map.map?.fit(bounds) }
    }

    private func load() async {
        phase = .loading
        guard let server = links.server else { return phase = .gone }
        guard case .found(let canvas) = await PublicLinksService().canvas(token: token, server: server) else { return phase = .gone }
        phase = .loaded(canvas)
        let body = CanvasBody(canvas.body)
        map.publicCanvas = CanvasRenderPlan.Canvas(id: canvas.id, body: body)
        map.onPublicTap = { tap in
            switch tap {
            case .mark(let id): if let mark = body.annotations.first(where: { $0.id == id }) { inspect(mark) }
            case .feature(let properties, let at, _):
                inspected = (CanvasInspection.inspect(properties, yes: t("canvases.inspect.yes"), no: t("canvases.inspect.no")), at, nil)
            case .nothing: inspected = nil
            }
        }
        frame(body)
    }
}
