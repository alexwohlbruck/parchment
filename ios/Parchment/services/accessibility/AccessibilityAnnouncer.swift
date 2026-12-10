import UIKit

/// Screen-reader announcements (24a): guidance prompts while the voice is muted, and status that only shows visually.
@MainActor
enum AccessibilityAnnouncer {
    static var isScreenReaderRunning: Bool { UIAccessibility.isVoiceOverRunning }

    /// Polite status is held back while guiding, so it never talks over a prompt.
    static func announce(_ text: String, priority: UIAccessibilityPriority = .default) {
        guard !text.isEmpty, priority == .high || !GuidanceStore.shared.isActive else { return }
        let message = NSAttributedString(string: text, attributes: [.accessibilitySpeechAnnouncementPriority: priority])
        UIAccessibility.post(notification: .announcement, argument: message)
    }
}
