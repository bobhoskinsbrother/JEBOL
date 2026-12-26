import BackgroundTasks
import Foundation
import OSLog
import UserNotifications
@_implementationOnly import JebolEngine

enum WakeRepeat: Int32 {
    case never = 0
    case daily = 1
    case weekly = 2
}

final class BackgroundWakes: NSObject, UNUserNotificationCenterDelegate {
    static let shared = BackgroundWakes()
    static let refreshIdentifier = (Bundle.main.bundleIdentifier ?? "dev.jebol.ios.app") + ".refresh"
    static let continuedIdentifier = (Bundle.main.bundleIdentifier ?? "dev.jebol.ios.app") + ".continued.script"
    private static let alarmPrefix = "jebol.alarm."
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "background")

    private var refreshing: [BGTask] = []
    private let continued = NSLock()
    private var continuing: BGTask?

    func install() {
        precondition(Thread.isMainThread)
        UNUserNotificationCenter.current().delegate = self
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.refreshIdentifier, using: .main) { task in
            self.beginRefresh(task)
        }
        if #available(iOS 26.0, *) {
            BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.continuedIdentifier, using: .main) { task in
                self.beginContinuing(task)
            }
        }
        _ = NativeRuntime.shared.observe { message in
            if message.kind == JEBOL_BRIDGE_FIRINGS_HANDLED { self.finishRefreshing(success: true) }
        }
    }

    static func identifier(forAlarm name: String) -> String { alarmPrefix + name }

    static func alarmName(fromIdentifier identifier: String) -> String? {
        identifier.hasPrefix(alarmPrefix) ? String(identifier.dropFirst(alarmPrefix.count)) : nil
    }

    static func date(fromMoment moment: UnsafePointer<Int32>, calendar: Calendar) -> Date? {
        DateComponents(calendar: calendar, year: Int(moment[0]), month: Int(moment[1]), day: Int(moment[2]),
                       hour: Int(moment[3]), minute: Int(moment[4]), second: Int(moment[5])).date
    }

    static func trigger(at date: Date, repeating: WakeRepeat, calendar: Calendar) -> UNCalendarNotificationTrigger {
        let fields: Set<Calendar.Component>
        switch repeating {
        case .never: fields = [.year, .month, .day, .hour, .minute, .second]
        case .daily: fields = [.hour, .minute, .second]
        case .weekly: fields = [.weekday, .hour, .minute, .second]
        }
        return UNCalendarNotificationTrigger(dateMatching: calendar.dateComponents(fields, from: date),
                                             repeats: repeating != .never)
    }

    func wake(at date: Date) {
        let request = BGAppRefreshTaskRequest(identifier: Self.refreshIdentifier)
        request.earliestBeginDate = date
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.refreshIdentifier)
        do {
            try BGTaskScheduler.shared.submit(request)
        } catch {
            Self.log.error("iOS refused the wake at \(date, privacy: .public): \(error.localizedDescription, privacy: .public)")
        }
    }

    func stopWaking() {
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.refreshIdentifier)
    }

    func notify(_ name: String, at date: Date, repeating: WakeRepeat) -> Bool {
        precondition(!Thread.isMainThread)
        let content = UNMutableNotificationContent()
        content.title = Bundle.main.object(forInfoDictionaryKey: "CFBundleName") as? String ?? "JEBOL"
        content.body = name
        content.sound = .default
        let request = UNNotificationRequest(identifier: Self.identifier(forAlarm: name), content: content,
                                            trigger: Self.trigger(at: date, repeating: repeating, calendar: .current))
        let center = UNUserNotificationCenter.current()
        let answered = DispatchSemaphore(value: 0)
        var accepted = false
        center.requestAuthorization(options: [.alert, .sound]) { granted, error in
            guard granted else {
                Self.log.error("notifications were not allowed: \(error?.localizedDescription ?? "refused", privacy: .public)")
                answered.signal()
                return
            }
            center.add(request) { error in
                accepted = error == nil
                answered.signal()
                if let error {
                    Self.log.error("iOS refused the alarm \(name, privacy: .public): \(error.localizedDescription, privacy: .public)")
                    center.getNotificationSettings { settings in
                        Self.log.error("""
                            the settings when iOS refused the alarm \(name, privacy: .public): \
                            authorisation \(settings.authorizationStatus.rawValue, privacy: .public), \
                            alerts \(settings.alertSetting.rawValue, privacy: .public), \
                            notification centre \(settings.notificationCenterSetting.rawValue, privacy: .public)
                            """)
                    }
                } else {
                    Self.log.notice("the alarm \(name, privacy: .public) is due at \(date, privacy: .public)")
                }
            }
        }
        answered.wait()
        return accepted
    }

    func cancelNotification(_ name: String) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [Self.identifier(forAlarm: name)])
    }

    func keepRunning(_ purpose: String) -> Bool {
        guard #available(iOS 26.0, *) else { return false }
        let request = BGContinuedProcessingTaskRequest(identifier: Self.continuedIdentifier, title: purpose,
                                                       subtitle: "")
        request.strategy = .queue
        do {
            try BGTaskScheduler.shared.submit(request)
            return true
        } catch {
            Self.log.error("iOS refused to keep the script running: \(error.localizedDescription, privacy: .public)")
            return false
        }
    }

    func stopKeepingRunning() {
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.continuedIdentifier)
        continued.lock()
        let task = continuing
        continuing = nil
        continued.unlock()
        task?.setTaskCompleted(success: true)
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        if ScriptNotifications.key(fromIdentifier: notification.request.identifier) != nil {
            return completionHandler([.banner, .list, .sound])
        }
        hearAlarm(notification.request.identifier)
        completionHandler([])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        if !ScriptNotifications.shared.hear(response) {
            hearAlarm(response.notification.request.identifier)
        }
        completionHandler()
    }

    private func hearAlarm(_ identifier: String) {
        guard let name = Self.alarmName(fromIdentifier: identifier) else { return }
        if !NativeRuntime.shared.fire(JEBOL_FIRING_ALARM, name: name) {
            Self.log.error("the runtime refused the alarm \(name, privacy: .public)")
        }
    }

    private func beginRefresh(_ task: BGTask) {
        precondition(Thread.isMainThread)
        refreshing.append(task)
        task.expirationHandler = { DispatchQueue.main.async { self.finishRefreshing(success: false) } }
        if !NativeRuntime.shared.fire(JEBOL_FIRING_WAKE) { finishRefreshing(success: false) }
    }

    private func finishRefreshing(success: Bool) {
        precondition(Thread.isMainThread)
        let finished = refreshing
        refreshing = []
        for task in finished { task.setTaskCompleted(success: success) }
    }

    private func beginContinuing(_ task: BGTask) {
        continued.lock()
        let replaced = continuing
        continuing = task
        continued.unlock()
        replaced?.setTaskCompleted(success: true)
        task.expirationHandler = { [weak self] in
            self?.stopKeepingRunning()
        }
    }
}

private func moment(_ pointer: UnsafePointer<Int32>?) -> Date? {
    guard let pointer else { return nil }
    return BackgroundWakes.date(fromMoment: pointer, calendar: .current)
}

private func text(_ bytes: UnsafePointer<UInt8>?, _ length: Int) -> String {
    guard let bytes else { return "" }
    return String(decoding: UnsafeBufferPointer(start: bytes, count: length), as: UTF8.self)
}

let wakeScheduler: UnsafeMutablePointer<jebol_wake_scheduler> = {
    let scheduler = UnsafeMutablePointer<jebol_wake_scheduler>.allocate(capacity: 1)
    scheduler.initialize(to: jebol_wake_scheduler(
        wake_at: { _, at in
            if let date = moment(at) { BackgroundWakes.shared.wake(at: date) }
        },
        stop_waking: { _ in BackgroundWakes.shared.stopWaking() },
        schedule_notification: { _, name, length, at, repeating in
            guard let date = moment(at), let repeating = WakeRepeat(rawValue: repeating) else { return 0 }
            return BackgroundWakes.shared.notify(text(name, length), at: date, repeating: repeating) ? 1 : 0
        },
        cancel_notification: { _, name, length in BackgroundWakes.shared.cancelNotification(text(name, length)) },
        keep_running: { _, purpose, length in BackgroundWakes.shared.keepRunning(text(purpose, length)) ? 1 : 0 },
        stop_keeping_running: { _ in BackgroundWakes.shared.stopKeepingRunning() }))
    return scheduler
}()
