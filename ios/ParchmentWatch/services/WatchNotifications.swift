import Foundation
import ParchmentKit
import os
import UserNotifications

/// The watch's own reminders: a departure's countdown (31d), Leave by (31d) and turn cues while guidance runs in the
/// background (31k). The system asks for permission the first time one is set.
enum WatchNotifications {
    private static let leaveById = "watch.leaveBy"

    static func countDown(_ countdown: DepartureCountdown, now: Date = .now) async {
        guard let at = countdown.reminder(now: now), await authorized() else { return }
        let content = UNMutableNotificationContent()
        content.title = "\(countdown.line.bullet.label) · \(countdown.line.headsign)"
        content.body = t("platform.departure.in", ["duration": DurationFormat.long(DepartureCountdown.lead)])
        content.interruptionLevel = .timeSensitive
        await schedule(id: countdown.id, content: content, at: at, now: now)
    }

    static func leaveBy(_ leave: WatchGlances.Leave, enabled: Bool, now: Date = .now) async {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [leaveById])
        guard let at = WatchLeaveBy.reminder(leave: leave.plan.leave, enabled: enabled, now: now), await authorized() else { return }
        let content = UNMutableNotificationContent()
        content.title = t("platform.widget.leaveBy.leaveNow")
        content.body = WatchLeaveBy.notification(place: leave.destination.name, plan: leave.plan)
        content.interruptionLevel = .timeSensitive
        await schedule(id: leaveById, content: content, at: at, now: now)
    }

    private static let cuePrefix = "watch.cue."
    private static let log = Logger(subsystem: "app.parchment.watch", category: "cues")

    /// Asked when a trip starts, so the first background cue doesn't wait on a prompt.
    static func prepareCues() async {
        _ = await authorized()
    }

    /// A turn, get-off or arrival with the app in the background taps the wrist through the system (spike S2's fallback).
    /// Each replaces the last, so Notification Center holds only the latest.
    static func cue(_ headline: String, id: String) async {
        guard await authorized() else { return }
        clearCues(except: cuePrefix + id)
        let content = UNMutableNotificationContent()
        content.body = headline
        content.sound = .default
        content.threadIdentifier = "guidance"
        content.interruptionLevel = .timeSensitive
        do {
            try await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: cuePrefix + id, content: content, trigger: nil))
            log.debug("cue posted \(id, privacy: .public)")
        } catch {
            log.error("cue not posted: \(error.localizedDescription, privacy: .public)")
        }
    }

    static func clearCues(except kept: String? = nil) {
        let center = UNUserNotificationCenter.current()
        center.getDeliveredNotifications { delivered in
            let ids = delivered.map(\.request.identifier).filter { $0.hasPrefix(cuePrefix) && $0 != kept }
            if !ids.isEmpty { center.removeDeliveredNotifications(withIdentifiers: ids) }
        }
    }

    static func wipe() {
        UNUserNotificationCenter.current().removeAllPendingNotificationRequests()
    }

    private static func schedule(id: String, content: UNNotificationContent, at: Date, now: Date) async {
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, at.timeIntervalSince(now)), repeats: false)
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
    }

    private static func authorized() async -> Bool {
        let center = UNUserNotificationCenter.current()
        switch await center.notificationSettings().authorizationStatus {
        case .authorized, .provisional, .ephemeral: return true
        case .notDetermined: return (try? await center.requestAuthorization(options: [.alert, .sound, .timeSensitive])) ?? false
        default: return false
        }
    }
}
