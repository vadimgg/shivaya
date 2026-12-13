import Foundation
import Observation
import UserNotifications

/// Owns the app's single daily local notification and the time it is set for. The pending request is the source of
/// truth for whether it is on. Edits run one at a time and the latest wins: one made while another is being applied
/// waits for it, then replaces anything still waiting. The time is saved once a reminder at it has been scheduled.
@MainActor
@Observable
final class ChantReminder {
    enum Status: Equatable {
        case off, scheduled(minute: Int), blocked

        var minute: Int? {
            if case let .scheduled(minute) = self { return minute }
            return nil
        }
    }

    enum Failure: Error {
        case couldNotSchedule

        var message: String { "Couldn’t schedule the daily reminder. Try again." }
    }

    /// What the listener asks of it: to read the system's state again, to turn it off, or to remind daily at a time
    /// (minutes after midnight).
    private enum Request: Equatable {
        case refresh, off, daily(minute: Int)
    }

    private static let identifier = "daily-chant-reminder"
    private static let minuteKey = "reminderMinute"

    private let center = UNUserNotificationCenter.current()
    private let defaults: UserDefaults
    private(set) var status = Status.off
    var failure: Failure?
    /// The time it is set for, or will be when turned on: minutes after midnight.
    private(set) var minute: Int
    /// The request being applied, and the latest one waiting behind it.
    private var applying: Request?
    private var waiting: Request?

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        minute = min(1439, max(0, defaults.object(forKey: Self.minuteKey) as? Int ?? 420))
    }

    /// What the controls show: the latest edit while it is applied (so a switch moves at once), else the status.
    var shown: Status {
        switch waiting ?? applying {
        case .daily(let minute): .scheduled(minute: minute)
        case .off: status == .blocked ? .blocked : .off
        case .refresh, nil: status
        }
    }

    func refresh() { submit(.refresh) }
    func turnOn() { submit(.daily(minute: minute)) }
    func turnOff() { submit(.off) }
    func remind(at minute: Int) { submit(.daily(minute: minute)) }

    private func submit(_ request: Request) {
        // a refresh never displaces an edit that is waiting
        if request != .refresh || waiting == nil { waiting = request }
        guard applying == nil else { return }
        Task { await applyWaiting() }
    }

    private func applyWaiting() async {
        while let request = waiting {
            waiting = nil
            applying = request
            await apply(request)
            applying = nil
        }
    }

    private func apply(_ request: Request) async {
        switch request {
        case .refresh:
            await readStatus()
        case .off:
            center.removePendingNotificationRequests(withIdentifiers: [Self.identifier])
            status = .off
        case .daily(let minute):
            do {
                guard try await isAllowed() else { status = .blocked; return }
                try await schedule(at: minute)
                status = .scheduled(minute: minute)
                self.minute = minute
                defaults.set(minute, forKey: Self.minuteKey)
            } catch {
                await readStatus()
                failure = .couldNotSchedule
            }
        }
    }

    private func isAllowed() async throws -> Bool {
        switch await center.notificationSettings().authorizationStatus {
        case .notDetermined: try await center.requestAuthorization(options: [.alert, .sound])
        case .authorized, .provisional, .ephemeral: true
        case .denied: false
        @unknown default: false
        }
    }

    private func schedule(at minute: Int) async throws {
        let content = UNMutableNotificationContent()
        content.title = "Time to chant"
        content.body = "Take a moment for your chant."
        content.sound = .default
        let time = DateComponents(hour: minute / 60, minute: minute % 60)
        let trigger = UNCalendarNotificationTrigger(dateMatching: time, repeats: true)
        try await center.add(UNNotificationRequest(identifier: Self.identifier, content: content, trigger: trigger))
    }

    private func readStatus() async {
        let settings = await center.notificationSettings()
        guard settings.authorizationStatus != .denied else { status = .blocked; return }
        let request = await center.pendingNotificationRequests().first { $0.identifier == Self.identifier }
        if let trigger = request?.trigger as? UNCalendarNotificationTrigger,
           let hour = trigger.dateComponents.hour, let minute = trigger.dateComponents.minute {
            status = .scheduled(minute: hour * 60 + minute)
        } else {
            status = .off
        }
    }
}
