import Charts
import ParchmentKit
import SwiftUI

/// `RouteInsights.vue` with `ElevationChart.vue` and `RouteProfileStats.vue`: the elevation chart coloured by a profile,
/// scrubbed to a point on the map, then the highest, lowest and steepest figures and the surface bar.
struct RouteInsightsView: View {
    let geometry: [[Double]]
    let elevation: [Double]?
    let segments: [JSONValue]
    let mode: String

    @State private var profile: RouteProfile = .incline
    @State private var scrub: Double?
    @State private var id = UUID()

    private let store = RouteInsightsStore.shared
    private static let chartHeight: CGFloat = 120

    private var distances: [Double] { RouteTrack.cumulativeDistances(geometry) }
    private var total: Double { distances.last ?? 0 }
    private var data: [ElevationProfile.Point] { ElevationProfile.profile(geometry, elevation: elevation) }
    private var edges: [RouteEdgeSegment] { RouteTrack.routeEdges(segments, distances) }

    /// `visibleTabs`: the mode's profiles; without edges only incline, which reads the elevation.
    private var profiles: [RouteProfile] {
        let forMode = RouteProfile.allCases.filter { $0.modes.contains(mode) }
        return edges.isEmpty ? forMode.filter { $0 == .incline } : forMode
    }

    private var profileEdges: [RouteEdgeSegment] { ElevationProfile.edges(for: profile, edges: edges, data: data) }

    var body: some View {
        let data = data
        let profileEdges = profileEdges
        VStack(alignment: .leading, spacing: 12) {
            if !profileEdges.isEmpty { header(profileEdges) }
            if data.count > 1 { chart(data, edges: profileEdges) }
            figures(data)
        }
        .onAppear(perform: syncProfile)
        .onChange(of: InputKey(geometry: geometry, profile: profile, mode: mode)) { syncProfile() }
        .onChange(of: scrub) { _, distance in
            store.owner = id
            store.hover = distance.flatMap { RouteTrack.pointAlong(geometry, distances, $0) } }
        .onDisappear { store.clear(id) }
    }

    private struct InputKey: Equatable {
        var geometry: [[Double]]
        var profile: RouteProfile
        var mode: String
    }

    /// Picks a profile the route can show (`defaultProfileForMode`, opening on incline) and colours the map line by it.
    private func syncProfile() {
        if !profiles.contains(profile) { profile = profiles.contains(.incline) ? .incline : profiles.first ?? .surface }
        let color = TravelModeColors.color(mode)
        store.owner = id
        store.color = color
        let colored = profileEdges
        guard profiles.contains(profile), !colored.isEmpty, total > 0, geometry.count > 1 else { return store.profile = nil }
        store.profile = .init(geometry: geometry, stops: RouteGradient.stops(colored, total: total, profile: profile, fallback: color, useCase: false))
    }

    // MARK: Header

    private func header(_ edges: [RouteEdgeSegment]) -> some View {
        let stats = RouteProfileStats.stats(edges, profile)
        return HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: RouteProfileStats.summary(stats, profile)).font(.subheadline.weight(.medium))
                FlowLayout(spacing: 10) {
                    ForEach(stats.prefix(4), id: \.key) { stat in
                        HStack(spacing: 5) {
                            Circle().fill((Color(css: stat.color) ?? .secondary)).frame(width: 6, height: 6)
                            Text(verbatim: "\(stat.percentage)% \(t(stat.labelKey).lowercased())")
                        }
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    }
                }
            }
            Spacer(minLength: 0)
            if profiles.count > 1 {
                Picker(selection: $profile) {
                    ForEach(profiles, id: \.self) { Text(verbatim: t($0.labelKey)).tag($0) }
                } label: {
                    Text("directions.colorBy.label")
                }
                .pickerStyle(.menu)
                .controlSize(.small)
                .fixedSize()
            }
        }
    }

    // MARK: Chart

    private func chart(_ data: [ElevationProfile.Point], edges: [RouteEdgeSegment]) -> some View {
        let domain = ElevationProfile.domain(data)
        let length = data.last?.distance ?? 0
        return Chart { marks(merged(ElevationProfile.runs(data, edges: edges), edges: edges), floor: domain.min) }
            .chartXScale(domain: 0...max(length, 1))
            .chartYScale(domain: domain.min...domain.max)
            .chartXAxis(.hidden)
            .chartYAxis(.hidden)
            .chartLegend(.hidden)
            .frame(height: Self.chartHeight)
            .chartOverlay(content: scrubber)
            .overlay(alignment: .topLeading) { topLabel(data) }
            .overlay(alignment: .bottom) { distanceLabels(length) }
            .overlay(alignment: .top) {
                if let scrub { callout(scrub, data: data).padding(.top, 6).allowsHitTesting(false) }
            }
            .background(.fill.quaternary, in: .rect(cornerRadius: 12, style: .continuous))
            .clipShape(.rect(cornerRadius: 12, style: .continuous))
            .accessibilityElement()
            .accessibilityLabel(Text("library.routeInsights.chart"))
            .accessibilityValue(Text(verbatim: ElevationProfile.range(data).map { "\(elevationText($0.min)) – \(elevationText($0.max))" } ?? ""))
    }

    @ChartContentBuilder
    private func marks(_ runs: [(color: Color, points: [ElevationProfile.Point])], floor: Double) -> some ChartContent {
        ForEach(Array(runs.enumerated()), id: \.offset) { index, run in
            let color = run.color
            ForEach(run.points, id: \.distance) { point in
                AreaMark(x: .value("d", point.distance), yStart: .value("e", floor), yEnd: .value("e", point.elevation),
                         series: .value("run", index))
                    .foregroundStyle(color.opacity(0.2))
                LineMark(x: .value("d", point.distance), y: .value("e", point.elevation), series: .value("run", index))
                    .foregroundStyle(color)
                    .lineStyle(StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
            }
        }
        if let scrub {
            RuleMark(x: .value("d", scrub)).foregroundStyle(Color.primary.opacity(0.25)).lineStyle(StrokeStyle(lineWidth: 1))
        }
    }

    /// A drag across the chart scrubs; lifting the finger clears the point.
    private func scrubber(_ proxy: ChartProxy) -> some View {
        GeometryReader { geo in
            Rectangle().fill(.clear).contentShape(.rect)
                .gesture(DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        guard let plot = proxy.plotFrame else { return }
                        let frame = geo[plot]
                        let x = min(max(value.location.x - frame.minX, 0), frame.width)
                        scrub = proxy.value(atX: x, as: Double.self)
                    }
                    .onEnded { _ in scrub = nil })
        }
    }

    @ViewBuilder
    private func topLabel(_ data: [ElevationProfile.Point]) -> some View {
        if let range = ElevationProfile.range(data) { chip(elevationText(range.max)).padding(8) }
    }

    private func distanceLabels(_ length: Double) -> some View {
        HStack {
            chip("0")
            Spacer()
            if length > 0 { chip(distanceText(length)) }
        }
        .padding(6)
    }

    /// Neighbouring runs of one colour drawn as one, so the fill has no seams.
    private func merged(_ runs: [ElevationProfile.Run], edges: [RouteEdgeSegment]) -> [(color: Color, points: [ElevationProfile.Point])] {
        runs.reduce(into: []) { out, run in
            let color = runColor(run.edgeIndex, edges: edges)
            if let last = out.last, last.color == color {
                out[out.count - 1].points += run.points.dropFirst()
            } else {
                out.append((color, run.points))
            }
        }
    }

    /// Unknown categories take the accent, as the web's `hsl(var(--primary))`.
    private func runColor(_ index: Int, edges: [RouteEdgeSegment]) -> Color {
        guard edges.indices.contains(index) else { return .accentColor }
        let category = RouteProfileColors.category(profile, edges[index])
        return category.group == "unknown" ? .accentColor : (Color(css: category.color) ?? .secondary)
    }

    private func chip(_ text: String) -> some View {
        Text(verbatim: text)
            .font(.caption2.weight(.medium))
            .monospacedDigit()
            .padding(.horizontal, 8)
            .padding(.vertical, 2)
            .background(.regularMaterial, in: .capsule)
    }

    /// The scrubbed point: distance and elevation, then each profile's category there.
    private func callout(_ distance: Double, data: [ElevationProfile.Point]) -> some View {
        let nearest = data.min { abs($0.distance - distance) < abs($1.distance - distance) }
        return VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 12) {
                Text(verbatim: distanceText(distance)).foregroundStyle(.secondary)
                if let nearest { Text(verbatim: elevationText(nearest.elevation)).fontWeight(.medium) }
            }
            ForEach(profiles, id: \.self) { tab in
                let tabEdges = ElevationProfile.edges(for: tab, edges: edges, data: data)
                let index = ElevationProfile.edgeIndex(tabEdges, distance)
                if index >= 0 {
                    let category = RouteProfileColors.category(tab, tabEdges[index])
                    if category.group != "unknown" {
                        HStack(spacing: 5) {
                            Circle().fill((Color(css: category.color) ?? .secondary)).frame(width: 6, height: 6)
                            Text(verbatim: t(category.labelKey) + grade(tab, tabEdges[index])).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .font(.caption)
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(.regularMaterial, in: .rect(cornerRadius: 10, style: .continuous))
    }

    private func grade(_ tab: RouteProfile, _ edge: RouteEdgeSegment) -> String {
        guard tab == .incline, let slope = edge.averageSlope else { return "" }
        return " · " + (slope > 0 ? "+" : "") + String(format: "%.1f%%", slope)
    }

    // MARK: Figures

    @ViewBuilder
    private func figures(_ data: [ElevationProfile.Point]) -> some View {
        let surfaces = SurfaceBreakdown.shares(edges, total: total)
        if let range = ElevationProfile.range(data) {
            Grid(alignment: .leading, horizontalSpacing: 8, verticalSpacing: 2) {
                GridRow {
                    figureLabel("library.routeInsights.highest")
                    figureLabel("library.routeInsights.lowest")
                    figureLabel("library.routeInsights.steepest")
                }
                GridRow {
                    figureValue(elevationText(range.max))
                    figureValue(elevationText(range.min))
                    figureValue("\(Int(ElevationProfile.maxGrade(data).rounded()))%")
                }
            }
        }
        if !surfaces.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                GeometryReader { geo in
                    HStack(spacing: 1) {
                        ForEach(surfaces, id: \.kind) { surface in
                            Rectangle().fill(surfaceColor(surface.kind))
                                .frame(width: max(0, geo.size.width * surface.share - 1))
                        }
                    }
                }
                .frame(height: 6)
                .clipShape(.capsule)
                .accessibilityElement()
                .accessibilityLabel(Text(verbatim: surfaces.map { shareText($0) }.joined(separator: ", ")))
                HStack(spacing: 12) {
                    ForEach(surfaces, id: \.kind) { surface in
                        HStack(spacing: 5) {
                            Circle().fill(surfaceColor(surface.kind)).frame(width: 6, height: 6)
                            Text(verbatim: shareText(surface)).monospacedDigit()
                        }
                    }
                }
                .font(.caption)
                .foregroundStyle(.secondary)
                .accessibilityHidden(true)
            }
        }
    }

    private func figureLabel(_ key: LocalizedStringKey) -> some View {
        Text(key).font(.caption).foregroundStyle(.secondary).frame(maxWidth: .infinity, alignment: .leading)
    }

    private func figureValue(_ value: String) -> some View {
        Text(verbatim: value).font(.subheadline.weight(.medium)).monospacedDigit().lineLimit(1)
    }

    private func surfaceColor(_ kind: SurfaceBreakdown.Kind) -> Color {
        switch kind {
        case .paved: .primary.opacity(0.7)
        case .unpaved: (Color(css: "#f59e0b") ?? .orange)
        case .unknown: .secondary.opacity(0.25)
        }
    }

    private func shareText(_ share: SurfaceBreakdown.Share) -> String {
        t("library.routeInsights.share", ["percent": "\(max(1, Int((share.share * 100).rounded())))%",
                                          "surface": t("library.routeInsights.surfaces.\(share.kind.rawValue)").lowercased()])
    }

    private func distanceText(_ meters: Double) -> String {
        DistanceFormat.format(meters: meters, units: AppStore.shared.unitSystem)
    }

    private func elevationText(_ meters: Double) -> String {
        OsmTagRows.elevation(meters, metric: AppStore.shared.unitSystem == .metric)
    }
}
