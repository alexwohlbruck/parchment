import SwiftUI

/// `AskAnswer.vue`: the answer, with the first mention of each cited place a link to it. An answer that arrives while
/// the user watches fades in glyph by glyph.
struct AskAnswerText: View {
    static let scheme = "parchment-ask-place"

    let text: String
    let names: [String]
    var reveals = false

    @State private var elapsed: Double?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        content
            .font(.body)
            .textRenderer(GlyphReveal(elapsed: elapsed ?? .infinity))
            .onAppear {
                guard reveals, !reduceMotion, elapsed == nil else { return }
                let duration = GlyphReveal.duration(for: text.count)
                elapsed = 0
                withAnimation(.linear(duration: duration)) { elapsed = duration }
            }
    }

    private var content: Text {
        AskText.splitMentions(text, names: names).reduce(Text(verbatim: "")) { result, part in
            switch part {
            case .text(let string):
                return Text("\(result)\(Text(verbatim: string))")
            case .mention(let name, let index):
                var link = AttributedString(name)
                link.link = URL(string: "\(Self.scheme)://\(index)")
                link.font = .body.weight(.semibold)
                link.foregroundColor = Theme.primary
                let pin = Text(Image(systemName: "mappin")).foregroundStyle(Theme.primary)
                return Text("\(result)\(pin)\u{2009}\(Text(link))")
            }
        }
    }
}

/// Fades each glyph in over 250 ms, 4 ms after the one before.
private struct GlyphReveal: TextRenderer, Animatable {
    static let step = 0.004
    static let fade = 0.25

    var elapsed: Double

    var animatableData: Double {
        get { elapsed }
        set { elapsed = newValue }
    }

    static func duration(for count: Int) -> Double { Double(count) * step + fade }

    func draw(layout: Text.Layout, in context: inout GraphicsContext) {
        var index = 0
        for line in layout {
            for run in line {
                for slice in run {
                    var copy = context
                    copy.opacity = elapsed.isInfinite ? 1 : min(max((elapsed - Double(index) * Self.step) / Self.fade, 0), 1)
                    copy.draw(slice)
                    index += 1
                }
            }
        }
    }
}
