import UIKit

/// Words typed straight onto the map, in a glass capsule at the mark's point. Text finishes on Return (Shift-Return
/// adds a line on a keyboard); a note takes Return as a new line and finishes with Done.
final class CanvasTypingField: UIView, UITextViewDelegate {
    var onFinish: ((String) -> Void)?

    private let glass = UIVisualEffectView(effect: UIGlassEffect())
    private let field = TypingTextView()
    private let placeholder = UILabel()
    private var isNote = false
    private static let minWidth: CGFloat = 140
    private static let maxWidth: CGFloat = 260

    override init(frame: CGRect) {
        super.init(frame: frame)
        glass.layer.cornerRadius = 18
        glass.clipsToBounds = true
        addSubview(glass)
        field.backgroundColor = .clear
        field.font = .preferredFont(forTextStyle: .body)
        field.textContainerInset = UIEdgeInsets(top: 8, left: 10, bottom: 8, right: 10)
        field.isScrollEnabled = false
        field.delegate = self
        field.onShiftReturn = { [weak self] in self?.field.insertText("\n") }
        glass.contentView.addSubview(field)
        placeholder.font = field.font
        placeholder.textColor = .placeholderText
        glass.contentView.addSubview(placeholder)
    }

    required init?(coder: NSCoder) { fatalError() }

    var isTyping: Bool { !isHidden }

    func begin(_ typing: CanvasDrawingStore.Typing) {
        isNote = typing.tool == .note
        field.text = typing.text
        field.returnKeyType = isNote ? .default : .done
        placeholder.text = String(localized: isNote ? "canvases.annotations.notePlaceholder" : "canvases.annotations.textPlaceholder")
        field.inputAccessoryView = isNote ? doneBar() : nil
        isHidden = false
        resize()
        field.becomeFirstResponder()
    }

    /// Finishes with whatever was typed; safe to call when not typing.
    func finish() {
        guard !isHidden else { return }
        isHidden = true
        let text = field.text ?? ""
        field.resignFirstResponder()
        onFinish?(text)
    }

    func cancel() {
        isHidden = true
        field.resignFirstResponder()
    }

    /// Keeps the capsule's centre on the mark's point.
    func place(at point: CGPoint) {
        center = point
    }

    private func doneBar() -> UIView {
        let bar = UIToolbar(frame: CGRect(x: 0, y: 0, width: 320, height: 44))
        bar.items = [UIBarButtonItem(systemItem: .flexibleSpace),
                     UIBarButtonItem(systemItem: .done, primaryAction: UIAction { [weak self] _ in self?.finish() })]
        return bar
    }

    private func resize() {
        let fitting = field.sizeThatFits(CGSize(width: Self.maxWidth, height: .greatestFiniteMagnitude))
        let size = CGSize(width: min(Self.maxWidth, max(Self.minWidth, fitting.width + 8)), height: max(36, fitting.height))
        let center = self.center
        bounds = CGRect(origin: .zero, size: size)
        self.center = center
        glass.frame = bounds
        field.frame = bounds
        placeholder.frame = bounds.insetBy(dx: 15, dy: 0)
        placeholder.isHidden = !(field.text ?? "").isEmpty
    }

    func textViewDidChange(_ textView: UITextView) { resize() }

    func textView(_ textView: UITextView, shouldChangeTextIn range: NSRange, replacementText text: String) -> Bool {
        guard text == "\n", !isNote else { return true }
        finish()
        return false
    }

    func textViewDidEndEditing(_ textView: UITextView) { finish() }
}

private final class TypingTextView: UITextView {
    var onShiftReturn: (() -> Void)?

    override var keyCommands: [UIKeyCommand]? {
        [UIKeyCommand(input: "\r", modifierFlags: .shift, action: #selector(shiftReturn))]
    }

    @objc private func shiftReturn() { onShiftReturn?() }
}
