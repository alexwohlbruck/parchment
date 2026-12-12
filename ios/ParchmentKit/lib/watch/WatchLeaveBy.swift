import Foundation

/// Leave by on the watch (31d): 23i's ranking and plans against the phone's context, and the reminder the user can
/// turn on.
public nonisolated enum WatchLeaveBy {
    /// The reminder goes this long before the plan leaves.
    public static let reminderLead: TimeInterval = 5 * 60

    /// Destinations in Leave by's order: a saved trip leaving soon, then the frequents by time of day.
    public static func ranked(_ context: WatchContext, here: Coordinates?, now: Date, calendar: Calendar = .current) -> [LeaveByDestination] {
        let destinations = context.leaveByDestinations
        return LeaveByPrediction.rank(now: now, here: here, frequents: destinations.frequents, trips: destinations.trips, calendar: calendar)
    }

    /// The first plan the user can still catch.
    public static func current(_ plans: [LeavePlan], arriveBy: Date?, now: Date) -> LeavePlan? {
        plans.first { LeaveByStatus.of(leave: $0.leave, arrive: $0.arrive, arriveBy: arriveBy, now: now) != nil }
    }

    /// When to remind: five minutes before leaving, if the user asked for it and that's still ahead.
    public static func reminder(leave: Date, enabled: Bool, now: Date) -> Date? {
        guard enabled else { return nil }
        let at = leave.addingTimeInterval(-reminderLead)
        return at > now ? at : nil
    }

    /// The plan in a few words: the first ride and when it leaves ("4 8:51"), else how long it takes.
    public static func summary(_ plan: LeavePlan) -> String {
        guard let ride = plan.rides.first else { return DurationFormat.short(plan.duration) }
        return "\(ride.bullet.label) \(ride.departs.formatted(date: .omitted, time: .shortened))"
    }

    /// *Leave now for Work · 4 8:51*.
    public static func notification(place: String, plan: LeavePlan) -> String {
        t("watch.leaveBy.notify", ["place": place, "plan": summary(plan)])
    }
}
