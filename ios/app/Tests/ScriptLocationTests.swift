import CoreLocation
import XCTest
@testable import JebolRuntime

final class ScriptLocationTests: XCTestCase {
    func testAPositionIsSpeltAsTheEngineReadsIt() {
        let location = CLLocation(coordinate: CLLocationCoordinate2D(latitude: 52.5163, longitude: 13.3777),
                                  altitude: 34, horizontalAccuracy: 12.5, verticalAccuracy: 3,
                                  timestamp: Date(timeIntervalSince1970: 1_796_637_015))
        XCTAssertEqual(ScriptLocation.spell(location, fine: true), "52.5163 13.3777 12.5 34.0 1796637015000 fine")
    }

    func testAPositionWithNoAltitudeSaysNone() {
        let location = CLLocation(coordinate: CLLocationCoordinate2D(latitude: 1.5, longitude: 2.5),
                                  altitude: 0, horizontalAccuracy: 3000, verticalAccuracy: -1,
                                  timestamp: Date(timeIntervalSince1970: 0))
        XCTAssertEqual(ScriptLocation.spell(location, fine: false), "1.5 2.5 3000.0 none 0 coarse")
    }

    func testOnlyTheWordsTheEngineSendsAreRead() {
        XCTAssertEqual(LocationAsked(precision: "fine", use: "always")?.always, true)
        XCTAssertEqual(LocationAsked(precision: "coarse", use: "in-use")?.fine, false)
        XCTAssertNil(LocationAsked(precision: "exact", use: "in-use"))
        XCTAssertNil(LocationAsked(precision: "fine", use: "sometimes"))
    }

    private let inUseOnly: [String: Any] = [
        "NSLocationWhenInUseUsageDescription": "Notes tags a note with where you wrote it",
        "UIBackgroundModes": ["fetch"],
    ]

    func testAWatchAlwaysInAnAppThatDeclaresLocationOnlyInUseIsRefusedBeforeIOSIsAsked() {
        let session = LocationSession(asked: LocationAsked(precision: "coarse", use: "always")!, declared: inUseOnly)
        var answered: HostAnswer?

        session.start(once: false, moved: { _ in XCTFail("no position without the background mode") },
                      lost: { answered = $0 })

        guard case .refused(let reason) = answered else { return XCTFail("answered \(String(describing: answered))") }
        XCTAssertTrue(reason.contains("location always"), reason)
    }

    func testAReadInAnAppThatDeclaresNoLocationIsRefusedRatherThanLeftWaitingForAPromptIOSNeverShows() {
        let session = LocationSession(asked: LocationAsked(precision: "fine", use: "in-use")!, declared: [:])
        var answered: HostAnswer?

        session.start(once: true, moved: { _ in XCTFail("no position without the declaration") },
                      lost: { answered = $0 })

        guard case .refused(let reason) = answered else { return XCTFail("answered \(String(describing: answered))") }
        XCTAssertTrue(reason.contains("does not declare location"), reason)
    }

    func testWhatEachAppDeclaresDecidesWhichUsesAreRefused() {
        let inUse = LocationAsked(precision: "fine", use: "in-use")!
        let always = LocationAsked(precision: "fine", use: "always")!
        XCTAssertNil(LocationSession.undeclaredUse(inUse, in: inUseOnly))
        XCTAssertNotNil(LocationSession.undeclaredUse(always, in: inUseOnly))
        XCTAssertNil(LocationSession.undeclaredUse(always, in: Bundle.main.infoDictionary ?? [:]),
                     "JEBOL's own app declares location always")
    }
}
