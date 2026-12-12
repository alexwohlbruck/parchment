import ParchmentKit
import SwiftUI

/// The whole trip at a glance (`TripStrip.vue`): the ground climbed on foot or by bike, 14's bar with the ends' stops,
/// hazard marks, the start and end times, and Color by with its legend.
struct TripStripView: View {
    let trip: TripOption
    let strip: [StripSegment]
    let stops: [TimelineStop]
    @Binding var colorBy: RouteProfile?
    var showsColorBy = true
    /// Live: the traveller's segment and metres into it, marked on the bar with what's ahead veiled.
    var progress: StripProgress?

    private static let inset: CGFloat = 22
    private static let profileHeight: CGFloat = 44

    var body: some View {
        let model = TripStrip.model(strip)
        let profiles = TripStrip.profiles(strip)
        VStack(alignment: .leading, spacing: 6) {
            if let colorBy { TripColorLegend(strip: strip, profile: colorBy).padding(.bottom, 6) }
            GeometryReader { geometry in
                let width = geometry.size.width
                let px = position(width: width)
                ZStack(alignment: .topLeading) {
                    if !model.profiles.isEmpty {
                        silhouette(model, px: px).frame(height: Self.profileHeight)
                    }
                    let markerX = progress.map { px(TripStrip.x(model, strip, index: $0.segment, offset: $0.offset)) }
                    TripBar(trip: trip, start: Self.inset, end: width - Self.inset, marker: markerX.map { $0 - Self.inset },
                            background: Color(.secondarySystemBackground))
                        .offset(y: barTop(model))
                    ForEach(Array(stops.filter { $0.role != .via }.enumerated()), id: \.offset) { _, stop in
                        WaypointNode(place: stop.place, size: 20)
                            .scaleEffect(0.8)
                            .position(x: stop.role == .origin ? Self.inset / 2 : width - Self.inset / 2, y: barTop(model) + TripBar.height / 2)
                    }
                    if let markerX {
                        marker(at: markerX, width: width, model: model)
                    }
                }
            }
            .frame(height: barTop(model) + TripBar.height)
            HStack {
                Text(verbatim: TripDisplay.clock(TripStrip.span(strip).start))
                Spacer(minLength: 8)
                if showsColorBy, !profiles.isEmpty { colorByMenu(profiles) }
                Spacer(minLength: 8)
                Text(verbatim: TripDisplay.clock(TripStrip.span(strip).end))
            }
            .font(.caption)
            .foregroundStyle(.secondary)
            .monospacedDigit()
        }
        .padding(12)
        .cardBackground(Color(.secondarySystemBackground), in: .rect(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .contain)
    }

    /// Where the traveller is: the silhouette ahead veiled (the bar veils its own), a dot on the bar and a dashed line down
    /// the silhouette.
    @ViewBuilder
    private func marker(at x: CGFloat, width: CGFloat, model: TripStripModel) -> some View {
        if !model.profiles.isEmpty {
            Rectangle()
                .fill(Color(.secondarySystemBackground).opacity(0.55))
                .frame(width: max(width + 12 - x, 0), height: barTop(model))
                .offset(x: x)
            Path { path in
                path.move(to: CGPoint(x: x, y: 2))
                path.addLine(to: CGPoint(x: x, y: Self.profileHeight))
            }
            .stroke(.tint, style: StrokeStyle(lineWidth: 1.5, dash: [2, 2]))
        }
        Circle()
            .fill(.tint)
            .overlay(Circle().strokeBorder(Color(.secondarySystemBackground), lineWidth: 2))
            .shadow(color: .black.opacity(0.15), radius: 1, y: 0.5)
            .frame(width: 14, height: 14)
            .position(x: x, y: barTop(model) + TripBar.height / 2)
    }

    /// The bar's top: under the silhouette when there is one, its centre on the profile's baseline.
    private func barTop(_ model: TripStripModel) -> CGFloat {
        model.profiles.isEmpty ? 0 : Self.profileHeight - TripBar.height / 2
    }

    /// A strip fraction in points, on the scale the bar lays its rides out on.
    private func position(width: CGFloat) -> (Double) -> CGFloat {
        let (t0, end) = TripStrip.span(strip)
        let span = max(60, end.timeIntervalSince(t0))
        let scale = TripBarScale.scale(trip.barSegments, start: t0, end: t0.addingTimeInterval(span), width: Double(width - 2 * Self.inset))
        return { f in Self.inset + CGFloat(scale(t0.addingTimeInterval(f * span))) }
    }

    private func silhouette(_ model: TripStripModel, px: @escaping (Double) -> CGFloat) -> some View {
        Canvas { context, size in
            let h = size.height
            let y = { (v: Double) in 2 + (1 - CGFloat(v)) * (h - 8) }
            for profile in model.profiles {
                guard let first = profile.points.first, let last = profile.points.last else { continue }
                var line = Path()
                for (i, p) in profile.points.enumerated() {
                    let point = CGPoint(x: px(p.x), y: y(p.y))
                    if i == 0 { line.move(to: point) } else { line.addLine(to: point) }
                }
                var area = line
                area.addLine(to: CGPoint(x: px(last.x), y: h))
                area.addLine(to: CGPoint(x: px(first.x), y: h))
                area.closeSubpath()
                for run in runs(model, index: profile.index) {
                    let clip = CGRect(x: px(run.x0), y: 0, width: max(px(run.x1) - px(run.x0), 0.5), height: h)
                    context.drawLayer { layer in
                        layer.clip(to: Path(clip))
                        layer.fill(area, with: .linearGradient(Gradient(colors: [run.color.opacity(0.3), run.color.opacity(0)]),
                                                               startPoint: .zero, endPoint: CGPoint(x: 0, y: h)))
                        layer.stroke(line, with: .color(run.color), style: StrokeStyle(lineWidth: 1.6, lineCap: .round, lineJoin: .round))
                    }
                }
            }
            for marker in model.markers {
                let x = px(marker.x)
                var triangle = Path()
                triangle.move(to: CGPoint(x: x, y: h - 13))
                triangle.addLine(to: CGPoint(x: x + 3.5, y: h - 8))
                triangle.addLine(to: CGPoint(x: x - 3.5, y: h - 8))
                triangle.closeSubpath()
                context.fill(triangle, with: .color(.orange))
            }
        }
        .accessibilityHidden(true)
    }

    /// A leg's colour runs: the colour-by categories it covers, else its line or mode colour end to end.
    private func runs(_ model: TripStripModel, index: Int) -> [(x0: Double, x1: Double, color: Color)] {
        let leg = model.legs[index]
        if let colorBy {
            let runs = TripStrip.colorRuns(strip[index], leg, colorBy)
            if !runs.isEmpty { return runs.map { ($0.x0, $0.x1, Color(css: $0.color)) } }
        }
        return [(leg.x0, leg.x1, Color(css: TravelModeColors.segmentColor(mode: leg.mode, lineColor: leg.lineColor)))]
    }

    private func colorByMenu(_ profiles: [RouteProfile]) -> some View {
        Menu {
            Picker(selection: $colorBy) {
                Text("directions.colorBy.mode").tag(RouteProfile?.none)
                ForEach(profiles, id: \.self) { profile in
                    Text(LocalizedStringKey(profile.labelKey)).tag(RouteProfile?.some(profile))
                }
            } label: {
                EmptyView()
            }
            .pickerStyle(.inline)
        } label: {
            HStack(spacing: 3) {
                Text("directions.colorBy.label")
                Text(LocalizedStringKey(colorBy?.labelKey ?? "directions.colorBy.mode")).fontWeight(.semibold).foregroundStyle(.primary)
                Image(systemName: "chevron.up.chevron.down").font(.caption2)
            }
            .font(.caption)
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .menuStyle(.button)
        .buttonStyle(.plain)
    }
}

/// What a colour-by shows: a summary, then each category's share (`TripColorLegend.vue`).
struct TripColorLegend: View {
    let strip: [StripSegment]
    let profile: RouteProfile

    var body: some View {
        let edges = strip.filter { TripStrip.canColorBy($0, profile) }.flatMap(\.edgeSegments)
        let stats = RouteProfileStats.stats(edges, profile)
        VStack(alignment: .leading, spacing: 6) {
            Text(verbatim: RouteProfileStats.summary(stats, profile)).font(.subheadline.weight(.semibold))
            FlowLayout(spacing: 10) {
                ForEach(stats, id: \.key) { stat in
                    HStack(spacing: 4) {
                        Circle().fill(Color(css: stat.color)).frame(width: 8, height: 8)
                        Text(verbatim: "\(stat.percentage)% \(t(stat.labelKey))").font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }
}

/// The traveller's place on the strip: the segment they're on and metres into it.
struct StripProgress: Equatable {
    var segment: Int
    var offset: Double
}
