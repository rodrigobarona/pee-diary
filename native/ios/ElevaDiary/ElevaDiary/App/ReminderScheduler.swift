import ElevaCore
import UserNotifications

/// Reminders are notifications the phone makes itself, at the same times every
/// day. Their text is neutral: it never says what was logged.
final class ReminderScheduler: NSObject, UNUserNotificationCenterDelegate {
    private let center: UNUserNotificationCenter?
    /// One change at a time, or two quick ones could leave the reminders of
    /// both.
    private var queue: Task<Void, Never>?

    /// Without a center, in tests, nothing is asked or scheduled.
    init(center: UNUserNotificationCenter? = .current()) {
        self.center = center
        super.init()
        center?.delegate = self
    }

    func isAllowed() async -> Bool {
        guard let center else { return true }
        return switch await center.notificationSettings().authorizationStatus {
        case .authorized, .provisional, .ephemeral: true
        default: false
        }
    }

    /// Asks the user the first time only; later it is the answer they gave.
    func requestPermission() async -> Bool {
        guard let center else { return true }
        return (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
    }

    /// Makes the scheduled reminders those of the settings. Does nothing when
    /// they already are, so it can be called often.
    func sync(_ settings: ReminderSettings, texts: Texts) {
        let requests = Self.requests(for: settings, texts: texts)
        enqueue { [self] center in
            let wanted = await isAllowed() ? requests : []
            let scheduled = await center.pendingNotificationRequests()
            guard Set(scheduled.map(Self.summary)) != Set(wanted.map(Self.summary)) else { return }
            center.removeAllPendingNotificationRequests()
            for request in wanted { try? await center.add(request) }
        }
    }

    func cancelAll() {
        enqueue { center in
            center.removeAllPendingNotificationRequests()
            center.removeAllDeliveredNotifications()
        }
    }

    private func enqueue(_ change: @escaping (UNUserNotificationCenter) async -> Void) {
        guard let center else { return }
        queue = Task { [queue] in
            await queue?.value
            await change(center)
        }
    }

    static func requests(for settings: ReminderSettings, texts: Texts) -> [UNNotificationRequest] {
        settings.times.map { time in
            let content = UNMutableNotificationContent()
            content.title = texts("settings.reminderNotificationTitle")
            content.body = texts("settings.reminderNotificationBody")
            content.sound = .default
            let trigger = UNCalendarNotificationTrigger(
                dateMatching: DateComponents(hour: time.hour, minute: 0), repeats: true
            )
            return UNNotificationRequest(identifier: time.id, content: content, trigger: trigger)
        }
    }

    private static func summary(_ request: UNNotificationRequest) -> [String] {
        [request.identifier, request.content.title, request.content.body]
    }

    /// Reminders also show while the app is open.
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }
}
