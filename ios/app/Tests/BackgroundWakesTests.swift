import XCTest
import UserNotifications
import JebolEngine
@testable import JebolRuntime

final class BackgroundWakesTests: XCTestCase {
    private var calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/London")!
        return calendar
    }()

    private func friday(hour: Int, minute: Int) -> Date {
        calendar.date(from: DateComponents(year: 2026, month: 12, day: 18, hour: hour, minute: minute, second: 0))!
    }

    func testAOneOffAlarmMatchesItsWholeDateOnce() {
        let trigger = BackgroundWakes.trigger(at: friday(hour: 10, minute: 30), repeating: .never, calendar: calendar)
        XCTAssertFalse(trigger.repeats)
        XCTAssertEqual(trigger.dateComponents.year, 2026)
        XCTAssertEqual(trigger.dateComponents.month, 12)
        XCTAssertEqual(trigger.dateComponents.day, 18)
        XCTAssertEqual(trigger.dateComponents.hour, 10)
        XCTAssertEqual(trigger.dateComponents.minute, 30)
    }

    func testADailyAlarmMatchesOnlyItsTimeOfDay() {
        let trigger = BackgroundWakes.trigger(at: friday(hour: 7, minute: 0), repeating: .daily, calendar: calendar)
        XCTAssertTrue(trigger.repeats)
        XCTAssertNil(trigger.dateComponents.day)
        XCTAssertNil(trigger.dateComponents.weekday)
        XCTAssertEqual(trigger.dateComponents.hour, 7)
        XCTAssertEqual(trigger.dateComponents.minute, 0)
    }

    func testAWeeklyAlarmMatchesItsWeekdayAndTime() {
        let trigger = BackgroundWakes.trigger(at: friday(hour: 7, minute: 15), repeating: .weekly, calendar: calendar)
        XCTAssertTrue(trigger.repeats)
        XCTAssertNil(trigger.dateComponents.day)
        XCTAssertEqual(trigger.dateComponents.weekday, 6)
        XCTAssertEqual(trigger.dateComponents.hour, 7)
        XCTAssertEqual(trigger.dateComponents.minute, 15)
    }

    func testAnAlarmsNotificationCarriesItsNameAndOthersAreNotAlarms() {
        let identifier = BackgroundWakes.identifier(forAlarm: "wake up")
        XCTAssertEqual(BackgroundWakes.alarmName(fromIdentifier: identifier), "wake up")
        XCTAssertNil(BackgroundWakes.alarmName(fromIdentifier: "someone.else"))
    }

    func testAMomentFromTheRuntimeIsReadAsALocalTime() {
        let moment: [Int32] = [2026, 12, 18, 10, 30, 15]
        let date = moment.withUnsafeBufferPointer { BackgroundWakes.date(fromMoment: $0.baseAddress!, calendar: calendar) }
        XCTAssertEqual(date, calendar.date(from: DateComponents(year: 2026, month: 12, day: 18,
                                                                 hour: 10, minute: 30, second: 15)))
    }

    func testTheWakeRepeatsAgreeWithTheRuntimesNumbers() {
        XCTAssertEqual(WakeRepeat(rawValue: 0), .never)
        XCTAssertEqual(WakeRepeat(rawValue: 1), .daily)
        XCTAssertEqual(WakeRepeat(rawValue: 2), .weekly)
        XCTAssertNil(WakeRepeat(rawValue: 3))
    }

    @MainActor
    func testAWakeReachesTheRuntimeAndIsReportedHandled() {
        let handled = expectation(description: "the runtime reports the wake handled")
        let token = NativeRuntime.shared.observe { message in
            if message.kind == JEBOL_BRIDGE_FIRINGS_HANDLED { handled.fulfill() }
        }
        defer { NativeRuntime.shared.removeObserver(token) }
        XCTAssertTrue(NativeRuntime.shared.fire(JEBOL_FIRING_WAKE))
        wait(for: [handled], timeout: 30)
    }
}
