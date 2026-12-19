import XCTest
import UniformTypeIdentifiers
import JebolEngine
@testable import JebolRuntime

final class PickedDocumentsTests: XCTestCase {
    private var folder: URL!
    private var defaults: UserDefaults!
    private var suite: String!

    override func setUpWithError() throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        suite = "jebol.picked.tests.\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: suite)
    }

    override func tearDownWithError() throws {
        defaults.removePersistentDomain(forName: suite)
        try? FileManager.default.removeItem(at: folder)
    }

    func testAPickIsNumberedAndWrittenToTheTableTheEngineReads() throws {
        let file = folder.appendingPathComponent("notes.txt")
        try Data("hi".utf8).write(to: file)
        let box = folder.appendingPathComponent("box", isDirectory: true)
        try FileManager.default.createDirectory(at: box, withIntermediateDirectories: true)
        let table = folder.appendingPathComponent("root-picks")
        let picked = PickedDocuments(table: table, bookmarks: defaults)
        XCTAssertEqual(picked.keep(file, isFolder: false).path, "/picked/1/notes.txt")
        XCTAssertEqual(picked.keep(box, isFolder: true).path, "/picked/2/box/")
        let written = try String(contentsOf: table, encoding: .utf8)
        XCTAssertEqual(written, "1\tnotes.txt\t\(file.path)\tfile\n2\tbox\t\(box.path)\tfolder\n")
    }

    func testPicksAreReopenedFromTheirBookmarks() throws {
        let file = folder.appendingPathComponent("kept.txt")
        try Data("kept".utf8).write(to: file)
        let table = folder.appendingPathComponent("root-picks")
        _ = PickedDocuments(table: table, bookmarks: defaults).keep(file, isFolder: false)
        try FileManager.default.removeItem(at: table)
        let reopened = PickedDocuments(table: table, bookmarks: defaults)
        reopened.reopen()
        XCTAssertEqual(reopened.picks[1]?.name, "kept.txt")
        XCTAssertTrue(try String(contentsOf: table, encoding: .utf8).hasPrefix("1\tkept.txt\t"))
    }

    func testAFilterAsksForTheTypesOfItsExtensions() {
        XCTAssertEqual(PickedDocuments.contentTypes(from: []), [.item])
        XCTAssertEqual(PickedDocuments.contentTypes(from: ["Text", "*.txt", "Pictures", "*.png; *.jpg"]),
                       [.plainText, .png, .jpeg])
        XCTAssertEqual(PickedDocuments.contentTypes(from: ["All", "*.*"]), [.item])
    }

    @MainActor
    func testAScriptReadsAndWritesAPickedFileWhereItIs() throws {
        let file = folder.appendingPathComponent("shared.txt")
        try Data("from outside".utf8).write(to: file)
        let path = PickedDocuments.shared.keep(file, isFolder: false).path
        XCTAssertEqual(try result(of: "also read/string %\(path) write %\(path) {from jebol}"), "\"from outside\"")
        XCTAssertEqual(try String(contentsOf: file, encoding: .utf8), "from jebol")
    }

    @MainActor
    private func result(of source: String) throws -> String {
        let runtime = NativeRuntime.shared
        let finished = expectation(description: "the script finishes")
        var run: UInt64 = 0
        var result = ""
        let token = runtime.observe { message in
            guard message.runID == run else { return }
            if message.kind == JEBOL_BRIDGE_RESULT || message.kind == JEBOL_BRIDGE_ERROR { result = message.text }
            if message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        run = try runtime.submit(source)
        wait(for: [finished], timeout: 15)
        return result
    }
}
