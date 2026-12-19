import XCTest
@testable import JebolRuntime

final class CarriedAppTests: XCTestCase {
    private var folder: URL!

    override func setUpWithError() throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    }

    override func tearDownWithError() throws {
        try FileManager.default.removeItem(at: folder)
    }

    func testTheEntryColourAndLookAreReadFromAppJsonAndTheEntrysTextFromItsFile() throws {
        try #"{"files":["main.reb","notes.txt"],"colour":"0.120.215","look":"material","entry":"main.reb"}"#
            .write(to: folder.appendingPathComponent("app.json"), atomically: true, encoding: .utf8)
        try "print {mine}".write(to: folder.appendingPathComponent("main.reb"), atomically: true, encoding: .utf8)

        let app = try XCTUnwrap(CarriedApp.read(folder: folder))

        XCTAssertEqual(app.entry, "main.reb")
        XCTAssertEqual(app.colour, "0.120.215")
        XCTAssertEqual(app.look, "material")
        XCTAssertEqual(app.folder, folder)
        XCTAssertEqual(try app.entrySource(), "print {mine}")
    }

    func testAnAppWithNoColourHasNone() throws {
        try #"{"files":["main.reb"],"look":"r3-2010","entry":"main.reb"}"#
            .write(to: folder.appendingPathComponent("app.json"), atomically: true, encoding: .utf8)

        let app = try XCTUnwrap(CarriedApp.read(folder: folder))

        XCTAssertNil(app.colour)
        XCTAssertEqual(app.look, "r3-2010")
    }

    func testAFolderWithNoAppJsonCarriesNoApp() {
        XCTAssertNil(CarriedApp.read(folder: folder))
    }

    func testJebolsOwnAppCarriesNoAppSoItShowsTheDevelopersScreen() {
        XCTAssertNil(CarriedApp.inBundle)
    }
}
