import SwiftUI

/// `AskAnswer.vue`: the answer, with the first mention of each cited place a link to it. An answer that arrives while
/// the user watches fades in word by word.
struct AskAnswerText: View {
    static let scheme = "parchment-ask-place"

    let text: String
    let names: [String]
    var reveals = false

    @State private var elapsed: Double?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let words = self.words
        words.text
            .font(.body)
            .textRenderer(WordReveal(elapsed: elapsed ?? .infinity))
            .onAppear {
                guard reveals, !reduceMotion, elapsed == nil else { return }
                let duration = WordReveal.duration(for: words.count)
                elapsed = 0
                withAnimation(.linear(duration: duration)) { elapsed = duration }
            }
    }

    /// The answer as one `Text`, each word (with its trailing space) tagged with its place in reading order.
    private var words: (text: Text, count: Int) {
        var index = 0
        var text = Text(verbatim: "")
        for part in AskText.splitMentions(self.text, names: names) {
            switch part {
            case .text(let string):
                for word in AskText.revealWords(string) {
                    text = Text("\(text)\(Text(verbatim: word).customAttribute(RevealWord(index: index)))")
                    index += 1
                }
            case .mention(let name, let place):
                var link = AttributedString(name)
                link.link = URL(string: "\(Self.scheme)://\(place)")
                link.font = .body.weight(.semibold)
                link.foregroundColor = Theme.primary
                let pin = Text(Image(systemName: "mappin")).foregroundStyle(Theme.primary)
                text = Text("\(text)\(Text("\(pin)\u{2009}\(Text(link))").customAttribute(RevealWord(index: index)))")
                index += 1
            }
        }
        return (text, index)
    }
}

private struct RevealWord: TextAttribute {
    var index: Int
}

/// Fades each word in over 250 ms, 14 ms after the one before (`AskAnswer.vue`).
private struct WordReveal: TextRenderer, Animatable {
    static let step = 0.014
    static let fade = 0.25

    var elapsed: Double

    var animatableData: Double {
        get { elapsed }
        set { elapsed = newValue }
    }

    static func duration(for count: Int) -> Double { Double(count) * step + fade }

    func draw(layout: Text.Layout, in context: inout GraphicsContext) {
        for line in layout {
            for run in line {
                var copy = context
                if !elapsed.isInfinite {
                    let index = Double(run[RevealWord.self]?.index ?? 0)
                    copy.opacity = min(max((elapsed - index * Self.step) / Self.fade, 0), 1)
                }
                copy.draw(run)
            }
        }
    }
}
