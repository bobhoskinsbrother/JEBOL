import CoreLocation
import XCTest
@testable import JebolApp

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
}
