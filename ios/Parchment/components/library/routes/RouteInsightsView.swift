import Charts
import ParchmentKit
import SwiftUI

/// `RouteInsights.vue` with `ElevationChart.vue`, `RouteProfileStats.vue`, `RouteClimbList.vue` and `RouteCueSheet.vue`:
/// the elevation chart coloured by a profile, scrubbed to a point on the map, the highest, lowest and steepest figures and
/// the surface bar, then the climbs and the turns.
struct RouteInsightsView: View {
    let geometry: [[Double]]
    let elevation: [Double]?
    let segments: [JSONValue]
    let mode: String

    @State private var profile: RouteProfile = .incline
    @State private var scrub: Double?
    @State private var selectedClimb: Int?
    @State private var pinned: [Double]?
    @State private var showsTurns = false
    @State private var id = UUID()
    @Environment(\.dynamicTypeSize) private var typeSize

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
        let climbs = Climbs.detect(data)
        let cues = RouteTrack.routeCues(segments, distances)
        VStack(alignment: .leading, spacing: 12) {
            if !profileEdges.isEmpty { header(profileEdges).opacity(scrub == nil ? 1 : 0) }
            if data.count > 1 { chart(data, edges: profileEdges, climbs: climbs) }
            figures(data)
            if !climbs.isEmpty { climbList(climbs) }
            if !cues.isEmpty { turnList(cues) }
        }
        .onAppear(perform: syncProfile)
        .onChange(of: InputKey(geometry: geometry, profile: profile, mode: mode)) { syncProfile() }
        .onChange(of: geometry) {
            selectedClimb = nil
            pinned = nil
            store.highlight = nil
        }
        .onChange(of: scrub) { syncHover() }
        .onChange(of: pinned) { syncHover() }
        .onDisappear { store.clear(id) }
    }

    /// The finger on the chart, else the turn last tapped.
    private func syncHover() {
        store.owner = id
        store.hover = scrub.flatMap { RouteTrack.pointAlong(geometry, distances, $0) } ?? pinned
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
        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
        return layout {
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
            if !typeSize.isAccessibilitySize { Spacer(minLength: 0) }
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

    private func chart(_ data: [ElevationProfile.Point], edges: [RouteEdgeSegment], climbs: [Climbs.Climb]) -> some View {
        let domain = ElevationProfile.domain(data)
        let length = data.last?.distance ?? 0
        let range = ElevationProfile.range(data)
        return Chart {
            bands(climbs, domain: domain)
            marks(merged(ElevationProfile.runs(data, edges: edges), edges: edges), floor: domain.min, data: data)
        }
            .chartXScale(domain: 0...max(length, 1))
            .chartYScale(domain: domain.min...domain.max)
            .chartXAxis {
                AxisMarks(values: [0, length]) { value in
                    AxisValueLabel(anchor: value.index == 0 ? .topLeading : .topTrailing) {
                        Text(verbatim: value.index == 0 ? "0" : distanceText(value.as(Double.self) ?? 0))
                    }
                }
            }
            .chartYAxis {
                AxisMarks(position: .trailing, values: range.map { [$0.min, $0.max] } ?? []) { value in
                    AxisGridLine(stroke: StrokeStyle(lineWidth: 0.5, dash: [2, 3]))
                    AxisValueLabel { Text(verbatim: elevationText(value.as(Double.self) ?? 0)) }
                }
            }
            .chartLegend(.hidden)
            .frame(height: Self.chartHeight)
            .chartOverlay(content: scrubber)
            .accessibilityElement()
            .accessibilityLabel(Text("library.routeInsights.chart"))
            .accessibilityValue(Text(verbatim: range.map { "\(elevationText($0.min)) – \(elevationText($0.max))" } ?? ""))
    }

    @ChartContentBuilder
    private func marks(_ runs: [(color: Color, points: [ElevationProfile.Point])], floor: Double,
                       data: [ElevationProfile.Point]) -> some ChartContent {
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
        if let scrub { scrubMarks(scrub, data: data) }
    }

    /// Each climb shaded across the chart, the picked one stronger, labelled with its category where it fits.
    @ChartContentBuilder
    private func bands(_ climbs: [Climbs.Climb], domain: (min: Double, max: Double)) -> some ChartContent {
        let length = max(climbs.last?.endDistance ?? 1, total)
        ForEach(Array(climbs.enumerated()), id: \.offset) { index, climb in
            let picked = index == selectedClimb
            RectangleMark(xStart: .value("d", climb.startDistance), xEnd: .value("d", climb.endDistance),
                          yStart: .value("e", domain.min), yEnd: .value("e", domain.max))
                .foregroundStyle(Color.primary.opacity(picked ? 0.12 : 0.04))
                .annotation(position: .overlay, alignment: .top, spacing: 4) {
                    if let label = categoryLabel(climb), (climb.endDistance - climb.startDistance) / length > 0.06 {
                        Text(verbatim: label)
                            .font(.caption2.weight(.medium))
                            .monospacedDigit()
                            .foregroundStyle(picked ? .primary : .secondary)
                            .padding(.top, 4)
                    }
                }
        }
    }

    @ChartContentBuilder
    private func scrubMarks(_ scrub: Double, data: [ElevationProfile.Point]) -> some ChartContent {
        let annotation = AnnotationOverflowResolution(x: .fit(to: .chart), y: .disabled)
        RuleMark(x: .value("d", scrub))
            .foregroundStyle(Color.primary.opacity(0.3))
            .lineStyle(StrokeStyle(lineWidth: 1))
            .annotation(position: .top, spacing: 4, overflowResolution: annotation) { callout(scrub, data: data) }
        if let point = ElevationProfile.nearest(data, scrub) {
            PointMark(x: .value("d", point.distance), y: .value("e", point.elevation))
                .symbolSize(70)
                .foregroundStyle(Color(css: TravelModeColors.color(mode)) ?? .accentColor)
            PointMark(x: .value("d", point.distance), y: .value("e", point.elevation))
                .symbolSize(20)
                .foregroundStyle(Color.white)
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

    /// The scrubbed point: distance and elevation, then each profile's category there.
    private func callout(_ distance: Double, data: [ElevationProfile.Point]) -> some View {
        let nearest = ElevationProfile.nearest(data, distance)
        return VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 8) {
                if let nearest { Text(verbatim: elevationText(nearest.elevation)).font(.subheadline.weight(.semibold)) }
                Text(verbatim: distanceText(distance)).foregroundStyle(.secondary)
            }
            .monospacedDigit()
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
        .fixedSize()
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 10, style: .continuous))
        .shadow(color: .black.opacity(0.12), radius: 6, y: 2)
    }

    private func grade(_ tab: RouteProfile, _ edge: RouteEdgeSegment) -> String {
        guard tab == .incline, let slope = edge.averageSlope else { return "" }
        return " · " + (slope > 0 ? "+" : "") + String(format: "%.1f%%", slope)
    }

    // MARK: Climbs and turns

    private func sectionTitle(_ key: String, count: Int) -> some View {
        HStack(spacing: 6) {
            Text(verbatim: t(key)).font(.subheadline.weight(.semibold))
            Text(verbatim: "\(count)").font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
        }
    }

    private func climbList(_ climbs: [Climbs.Climb]) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            sectionTitle("library.routeInsights.climbs", count: climbs.count)
            ForEach(Array(climbs.enumerated()), id: \.offset) { index, climb in
                climbRow(climb, picked: index == selectedClimb) { pick(index, climbs: climbs) }
            }
            .padding(.horizontal, -8)
        }
        .padding(.top, 4)
    }

    private func climbRow(_ climb: Climbs.Climb, picked: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: t("library.routeInsights.climb", ["distance": distanceText(climb.length),
                                                                     "grade": String(format: "%.1f%%", climb.averageGrade)]))
                        .font(.subheadline.weight(.medium))
                    Text(verbatim: t("library.routeInsights.climbDetail", ["gain": elevationText(climb.gain),
                                                                           "grade": "\(Int(climb.maxGrade.rounded()))%",
                                                                           "distance": distanceText(climb.startDistance)]))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .lineLimit(1)
                .monospacedDigit()
                Spacer(minLength: 0)
                if let label = categoryLabel(climb) {
                    Text(verbatim: label)
                        .font(.caption.weight(.semibold))
                        .monospacedDigit()
                        .foregroundStyle(picked ? Color.accentColor : .secondary)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(picked ? Color.accentColor.opacity(0.15) : Color.primary.opacity(0.06), in: .capsule)
                }
            }
            .padding(.horizontal, 8)
            .frame(minHeight: 44)
            .background(picked ? Color.primary.opacity(0.06) : .clear, in: .rect(cornerRadius: 10, style: .continuous))
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(picked ? .isSelected : [])
    }

    private func categoryLabel(_ climb: Climbs.Climb) -> String? {
        switch climb.category {
        case .hc: t("library.routeInsights.categoryHC")
        case let category?: t("library.routeInsights.category", ["category": category.rawValue])
        case nil: nil
        }
    }

    /// A second tap lets the climb go; a new pick glows on the map and frames it.
    private func pick(_ index: Int, climbs: [Climbs.Climb]) {
        selectedClimb = selectedClimb == index ? nil : index
        store.owner = id
        guard let index = selectedClimb else { return store.highlight = nil }
        let stretch = RouteTrack.sliceAlong(geometry, distances, from: climbs[index].startDistance, to: climbs[index].endDistance)
        store.highlight = stretch
        MapStore.shared.fit(stretch.map { Coordinates(lat: $0[1], lng: $0[0]) }, maxZoom: 22)
    }

    private func turnList(_ cues: [RouteTrack.Cue]) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Button {
                withAnimation(.snappy) { showsTurns.toggle() }
            } label: {
                HStack {
                    sectionTitle("library.routeInsights.turns", count: cues.count)
                    Spacer()
                    Image(systemName: "chevron.down")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .rotationEffect(.degrees(showsTurns ? 180 : 0))
                }
                .frame(minHeight: 32)
                .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(.isHeader)
            .accessibilityHint(Text(showsTurns ? "general.collapse" : "general.expand"))
            if showsTurns {
                LazyVStack(spacing: 0) {
                    ForEach(Array(cues.enumerated()), id: \.offset) { index, cue in
                        turnRow(cue, since: index > 0 ? cue.startDistance - cues[index - 1].startDistance : nil)
                    }
                }
                .padding(.horizontal, -8)
            }
        }
    }

    private func turnRow(_ cue: RouteTrack.Cue, since: Double?) -> some View {
        Button {
            pinned = cue.coordinate
            MapStore.shared.fit([Coordinates(lat: cue.coordinate[1], lng: cue.coordinate[0])], maxZoom: 17)
        } label: {
            HStack(spacing: 12) {
                ManeuverIconView(kind: ManeuverKind(type: cue.type, modifier: cue.modifier), exit: cue.exitNumber, size: 20)
                    .foregroundStyle(.secondary)
                    .frame(width: 24)
                Text(verbatim: cue.text).font(.subheadline).lineLimit(2).frame(maxWidth: .infinity, alignment: .leading)
                VStack(alignment: .trailing, spacing: 0) {
                    if let since { Text(verbatim: distanceText(since)).font(.caption) }
                    Text(verbatim: distanceText(cue.startDistance)).font(.caption2).foregroundStyle(.secondary)
                }
                .monospacedDigit()
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }

    // MARK: Figures

    @ViewBuilder
    private func figures(_ data: [ElevationProfile.Point]) -> some View {
        let surfaces = SurfaceBreakdown.shares(edges, total: total)
        if let range = ElevationProfile.range(data) {
            let figures: [(LocalizedStringKey, String)] = [("library.routeInsights.highest", elevationText(range.max)),
                                                            ("library.routeInsights.lowest", elevationText(range.min)),
                                                            ("library.routeInsights.steepest", "\(Int(ElevationProfile.maxGrade(data).rounded()))%")]
            if typeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(Array(figures.enumerated()), id: \.offset) { _, figure in
                        VStack(alignment: .leading, spacing: 0) { figureLabel(figure.0); figureValue(figure.1) }
                    }
                }
            } else {
                Grid(alignment: .leading, horizontalSpacing: 8, verticalSpacing: 2) {
                    GridRow { ForEach(Array(figures.enumerated()), id: \.offset) { figureLabel($0.element.0) } }
                    GridRow { ForEach(Array(figures.enumerated()), id: \.offset) { figureValue($0.element.1) } }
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
                FlowLayout(spacing: 12) {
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
