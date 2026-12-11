import SwiftUI

/// A numeric code drawn as boxes over one invisible field, so paste and one-time-code AutoFill
/// fill every box at once.
struct OneTimeCodeField: View {
    @Binding var code: String
    var length = 8
    var groupSize = 4

    @FocusState private var focused: Bool

    var body: some View {
        HStack(spacing: 6) {
            ForEach(0..<length, id: \.self) { index in
                if index > 0, index.isMultiple(of: groupSize) {
                    Text("–").foregroundStyle(.tertiary)
                }
                box(at: index)
            }
        }
        .overlay {
            TextField("", text: digits)
                .textContentType(.oneTimeCode)
                .keyboardType(.numberPad)
                .focused($focused)
                .foregroundStyle(.clear)
                .tint(.clear)
                .accessibilityLabel(Text("auth.otp.title"))
        }
        .onAppear { focused = true }
    }

    private var digits: Binding<String> {
        Binding(
            get: { code },
            set: { code = String($0.filter(\.isASCIIDigit).prefix(length)) }
        )
    }

    private func box(at index: Int) -> some View {
        let characters = Array(code)
        let isCurrent = focused && index == min(code.count, length - 1)
        return Text(index < characters.count ? String(characters[index]) : "")
            .font(.title3.monospacedDigit().weight(.semibold))
            .frame(maxWidth: .infinity)
            .frame(height: 48)
            .background(.fill.tertiary, in: .rect(cornerRadius: 10, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(isCurrent ? Theme.primary : .clear, lineWidth: 2)
            }
            .accessibilityHidden(true)
    }
}

private extension Character {
    var isASCIIDigit: Bool { isASCII && isNumber }
}
