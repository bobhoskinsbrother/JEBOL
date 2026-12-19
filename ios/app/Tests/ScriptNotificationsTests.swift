import XCTest
@testable import JebolRuntime

final class ScriptNotificationsTests: XCTestCase {
    func testAKeyIsCarriedInTheIdentifierAndReadBack() {
        let identifier = ScriptNotifications.identifier(forKey: "tinbox")
        XCTAssertEqual(ScriptNotifications.key(fromIdentifier: identifier), "tinbox")
        XCTAssertNil(ScriptNotifications.key(fromIdentifier: "jebol.alarm.ring"))
    }

    func testANotificationIsReadAsItsKeyTitleAndBody() {
        let read = ScriptNotifications.read("tinbox\nNew message\nFrom Sam\nand more")
        XCTAssertEqual(read?.key, "tinbox")
        XCTAssertEqual(read?.title, "New message")
        XCTAssertEqual(read?.body, "From Sam\nand more")
        XCTAssertEqual(ScriptNotifications.read("u1\nBare\n")?.body, "")
    }

    func testANotificationWithoutAKeyOrTitleIsNotRead() {
        XCTAssertNil(ScriptNotifications.read("\nTitle\n"))
        XCTAssertNil(ScriptNotifications.read("key\n\nbody"))
        XCTAssertNil(ScriptNotifications.read("key only"))
    }
}
