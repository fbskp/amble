import Foundation
import UserNotifications

/// An optional daily reminder, off by default. Scheduled on the phone only (no server, no account): the next week of
/// reminders is queued whenever the app updates its history, and today's is dropped once a walk has started or is done.
@MainActor
enum Reminder {
    static let enabledKey = "reminderEnabled"
    static let minutesKey = "reminderMinutes"
    static let defaultMinutes = 18 * 60
    private static let prefix = "amble.reminder."
    private static let days = 7

    static var isEnabled: Bool { UserDefaults.standard.bool(forKey: enabledKey) }
    static var minutes: Int { UserDefaults.standard.object(forKey: minutesKey) as? Int ?? defaultMinutes }

    /// Asks iOS for permission to show notifications. Returns whether it is granted.
    static func requestAccess() async -> Bool {
        (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert])) ?? false
    }

    private static let messages: [LocalizedStringResource] = [
        "Psst. The belt is free, and your companion has started yawning.",
        "Time for a slow stroll? Even a few minutes count.",
        "Your weekly goals won't walk themselves. A short stroll?",
        "A message from a very patient friend: it's walk o'clock.",
        "Even a snail gets there in the end. Shall we start today?",
        "No pressure. Just a gentle nudge towards the belt.",
        "Slow steps count too. The belt is waiting.",
        "Your companion has been eyeing the belt all day.",
    ]

    private static var isWalking: Bool {
        let manual = ManualWalk.shared
        if manual.isRunning || manual.isAwaitingDetails { return true }
        // Creating the pad connection asks for permissions, so not before the safety notice.
        return Onboarding.isAcknowledged && PadConnection.shared.hasOpenWalk
    }

    /// Replaces the queued reminders with the next week's, or with none when the reminder is off.
    static func reschedule(now: Date = Date(), calendar: Calendar = .current) async {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: (0..<days).map { prefix + "\($0)" })
        guard isEnabled else { return }
        let status = await center.notificationSettings().authorizationStatus
        guard status == .authorized || status == .provisional || status == .ephemeral else { return }

        // A walk that is still open is not in the history yet, but it counts just as much.
        let walkedToday = GoalsStore.shared.walkedToday || isWalking
        let minutes = Self.minutes
        for offset in 0..<days {
            guard let day = calendar.date(byAdding: .day, value: offset, to: now),
                  let fire = calendar.date(bySettingHour: minutes / 60, minute: minutes % 60, second: 0, of: day),
                  fire > now else { continue }
            if offset == 0 && walkedToday { continue }   // no nagging after a walk

            let content = UNMutableNotificationContent()
            content.title = "Amble"
            // A different line each day, the same one for the same day however often this runs.
            let index = Int(fire.timeIntervalSinceReferenceDate / 86_400) % messages.count
            content.body = String(localized: messages[index])
            let parts = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: fire)
            let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
            try? await center.add(UNNotificationRequest(identifier: prefix + "\(offset)", content: content, trigger: trigger))
        }
    }
}
