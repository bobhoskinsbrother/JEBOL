import Foundation
import OSLog
import UserNotifications
@_implementationOnly import JebolEngine

final class ScriptNotifications {
    static let shared = ScriptNotifications()
    static let category = "jebol.note"
    private static let prefix = "jebol.note."
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "notifications")

    static func identifier(forKey key: String) -> String { prefix + key }

    static func key(fromIdentifier identifier: String) -> String? {
        identifier.hasPrefix(prefix) ? String(identifier.dropFirst(prefix.count)) : nil
    }

    static func read(_ asked: String) -> (key: String, title: String, body: String)? {
        let lines = asked.split(separator: "\n", maxSplits: 2, omittingEmptySubsequences: false).map(String.init)
        guard lines.count == 3, !lines[0].isEmpty, !lines[1].isEmpty else { return nil }
        return (lines[0], lines[1], lines[2])
    }

    func install() {
        let category = UNNotificationCategory(identifier: Self.category, actions: [], intentIdentifiers: [],
                                              options: [.customDismissAction])
        UNUserNotificationCenter.current().setNotificationCategories([category])
    }

    func show(_ asked: String, reply: @escaping (HostAnswer) -> Void) {
        guard let shown = Self.read(asked) else { return reply(.refused("a notification needs a key and a title")) }
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { granted, error in
            guard granted else {
                DispatchQueue.main.async {
                    reply(error.map { .refused($0.localizedDescription) } ?? .nothing)
                }
                return
            }
            let content = UNMutableNotificationContent()
            content.title = shown.title
            content.body = shown.body
            content.categoryIdentifier = Self.category
            let request = UNNotificationRequest(identifier: Self.identifier(forKey: shown.key), content: content,
                                                trigger: nil)
            center.add(request) { added in
                DispatchQueue.main.async {
                    reply(added.map { .refused($0.localizedDescription) } ?? .given(""))
                }
            }
        }
    }

    func takeBack(_ key: String) {
        let identifier = Self.identifier(forKey: key)
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [identifier])
        center.removeDeliveredNotifications(withIdentifiers: [identifier])
    }

    func hear(_ response: UNNotificationResponse) -> Bool {
        guard let key = Self.key(fromIdentifier: response.notification.request.identifier) else { return false }
        let kind = response.actionIdentifier == UNNotificationDismissActionIdentifier
            ? JEBOL_FIRING_NOTIFICATION_DISMISSED
            : JEBOL_FIRING_NOTIFICATION_CLICKED
        Self.log.notice("iOS says a notification was \(kind == JEBOL_FIRING_NOTIFICATION_DISMISSED ? "dismissed" : "clicked", privacy: .public)")
        if !NativeRuntime.shared.fire(kind, name: key) {
            Self.log.error("the runtime refused the answer to \(key, privacy: .public)")
        }
        return true
    }
}
