import SwiftUI

/// `CanvasAnnotationStyle.vue`: a tool's style rows, for the next mark's popover and a mark's own page. Values are
/// read resolved and written as the mark stores them; opacities show as percentages.
struct CanvasStyleRows: View {
    let tool: CanvasTool
    let style: AnnotationStyle.Resolved
    let color: String
    let icon: String
    let set: (CanvasDrawStyle.Option, JSONValue?) -> Void
    var showsColor = true

    var body: some View {
        let options = CanvasDrawStyle.options(tool)
        if showsColor, options.contains(.color) {
            Section("canvases.annotations.color") {
                CanvasPaletteRow(selection: color) { set(.color, .string($0)) }
            }
        }
        if options.contains(.icon) {
            Section {
                NavigationLink {
                    IconPicker(look: Binding(get: { IconLook(icon: icon, iconPack: .lucide, color: color) },
                                             set: { if let icon = $0.icon { set(.icon, .string(icon)) } }),
                               showsColors: false, lucideOnly: true)
                } label: {
                    LabeledContent("canvases.annotations.icon") {
                        ItemIcon(icon, iconPack: .lucide, color: ThemeColor(rawValue: color) ?? .compass, size: .xs)
                    }
                }
                segmented("canvases.annotations.markerShape", option: .markerShape, value: style.markerShape,
                          choices: ["disc", "square", "glyph"], key: "canvases.annotations.markerShapes")
                slider("canvases.annotations.markerSize", option: .markerSize, value: style.markerSize)
            }
        }
        let stroke = options.contains(.strokeWidth)
        if stroke {
            Section {
                slider("canvases.annotations.strokeWidth", option: .strokeWidth, value: style.strokeWidth)
                dashes
                slider("canvases.annotations.strokeOpacity", option: .strokeOpacity, value: style.strokeOpacity, percent: true)
                if options.contains(.strokeCap) {
                    segmented("canvases.annotations.strokeCap", option: .strokeCap, value: style.strokeCap,
                              choices: ["round", "butt", "square"], key: "canvases.annotations.strokeCaps")
                }
            }
        }
        if options.contains(.fillColor) {
            Section("canvases.annotations.fillColor") {
                CanvasPaletteRow(selection: style.fillColor) { set(.fillColor, .string($0)) }
                slider("canvases.annotations.fillOpacity", option: .fillOpacity, value: style.fillOpacity, percent: true)
            }
        }
        if options.contains(.labelSize) {
            Section {
                slider(tool == .text || tool == .note ? "canvases.annotations.textSize" : "canvases.annotations.labelSize",
                       option: .labelSize, value: style.labelSize)
                if options.contains(.textBackground) {
                    segmented("canvases.annotations.textBackground", option: .textBackground, value: style.textBackground,
                              choices: ["none", "halo", "plate"], key: "canvases.annotations.textBackgrounds")
                }
            }
        }
    }

    private func slider(_ title: LocalizedStringKey, option: CanvasDrawStyle.Option, value: Double, percent: Bool = false) -> some View {
        let range = CanvasDrawStyle.range(option)!
        let shown = percent ? value * 100 : value
        return VStack(alignment: .leading, spacing: 2) {
            LabeledContent(title) {
                Text(verbatim: percent ? CanvasDrawStyle.percentLabel(value) : shown.formatted(.number.precision(.fractionLength(0...1))))
                    .monospacedDigit()
            }
            Slider(value: Binding(get: { shown }, set: { set(option, .number(percent ? $0 / 100 : $0)) }),
                   in: range.min...range.max, step: range.step)
        }
        .frame(minHeight: 44)
    }

    private func segmented(_ title: LocalizedStringKey, option: CanvasDrawStyle.Option, value: String, choices: [String], key: String) -> some View {
        Picker(title, selection: Binding(get: { value }, set: { set(option, .string($0)) })) {
            ForEach(choices, id: \.self) { choice in
                Text(LocalizedStringKey(stringLiteral: "\(key).\(choice)")).tag(choice)
            }
        }
        .pickerStyle(.menu)
        .frame(minHeight: 44)
    }

    /// Three segments drawn as the dash itself.
    private var dashes: some View {
        LabeledContent("canvases.annotations.strokeStyle") {
            Picker("canvases.annotations.strokeStyle", selection: Binding(get: { style.strokeStyle }, set: { set(.strokeStyle, .string($0)) })) {
                ForEach(["solid", "dashed", "dotted"], id: \.self) { dash in
                    Image(uiImage: Self.dashImage(dash))
                        .accessibilityLabel(Text(LocalizedStringKey(stringLiteral: "canvases.annotations.strokeStyles.\(dash)")))
                        .tag(dash)
                }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .frame(width: 168)
        }
        .frame(minHeight: 44)
    }

    private static func dashImage(_ dash: String) -> UIImage {
        let size = CGSize(width: 28, height: 8)
        return UIGraphicsImageRenderer(size: size).image { _ in
            let path = UIBezierPath()
            path.move(to: CGPoint(x: 2, y: 4))
            path.addLine(to: CGPoint(x: 26, y: 4))
            path.lineWidth = 2.5
            path.lineCapStyle = dash == "dotted" ? .round : .butt
            switch dash {
            case "dashed": path.setLineDash([5, 3.5], count: 2, phase: 0)
            case "dotted": path.setLineDash([0.01, 4.5], count: 2, phase: 0)
            default: break
            }
            UIColor.black.setStroke()
            path.stroke()
        }
        .withRenderingMode(.alwaysTemplate)
    }
}

/// 13b's palette, with a custom colour.
struct CanvasPaletteRow: View {
    let selection: String
    let pick: (String) -> Void

    var body: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 10) {
                ForEach(IconPicker.colors, id: \.self) { color in
                    Button { pick(color.rawValue) } label: {
                        Circle()
                            .fill(Color(uiColor: UIColor(css: CSSColor(ThemeColor.hex(color.rawValue)) ?? CSSColor("#888888")!)))
                            .frame(width: 28, height: 28)
                            .overlay {
                                if selection == color.rawValue || selection.lowercased() == ThemeColor.hex(color.rawValue).lowercased() {
                                    Circle().strokeBorder(Color.primary, lineWidth: 2).padding(-4)
                                }
                            }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text(verbatim: color.rawValue))
                }
                ColorPicker(selection: Binding(get: { Color(uiColor: UIColor(css: CSSColor(ThemeColor.hex(selection)) ?? CSSColor("#888888")!)) },
                                               set: { pick(UIColor($0).hexString) }), supportsOpacity: false) { EmptyView() }
                    .labelsHidden()
                    .frame(width: 28, height: 28)
            }
            .padding(.vertical, 6)
            .padding(.horizontal, 2)
        }
        .scrollIndicators(.hidden)
    }
}
