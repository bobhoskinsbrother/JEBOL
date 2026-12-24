import Combine
import XCTest
@testable import JebolRuntime

final class DevServerTests: XCTestCase {
    private var folder: URL!
    private var standIn: StandInDevServer!
    private var server: DevServer!

    override func setUpWithError() throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        standIn = try StandInDevServer()
        server = DevServer(port: standIn.begin(), folder: folder)
    }

    override func tearDownWithError() throws {
        standIn.end()
        try? FileManager.default.removeItem(at: folder)
    }

    private func read(_ name: String) throws -> String {
        try String(contentsOf: server.folder.appendingPathComponent(name), encoding: .utf8)
    }

    func testEveryFileListedIsFetchedUnderItsOwnName() throws {
        standIn.give(start: "one-0", list: "aa main.reb\nbb photos/a%20caf%C3%A9.txt\n",
                     files: ["main.reb": "print 1", "photos/a%20caf%C3%A9.txt": "coffee"])

        let fetched = try server.fetch()
        try server.stand(fetched)

        XCTAssertEqual(fetched.start, "one-0")
        XCTAssertEqual(try read("main.reb"), "print 1")
        XCTAssertEqual(try read("photos/a café.txt"), "coffee")
    }

    func testOnlyWhatChangedIsAskedForAgainAndAFileThatHasGoneIsTheAppsNoMore() throws {
        standIn.give(start: "one-0", list: "aa main.reb\nbb words.txt\ncc gone.txt\n",
                     files: ["main.reb": "print 1", "words.txt": "words", "gone.txt": "gone"])
        try server.stand(server.fetch())
        standIn.give(start: "one-1", list: "a2 main.reb\nbb words.txt\n", files: ["main.reb": "print 2"])

        try server.stand(server.fetch())

        XCTAssertEqual(standIn.filesAsked(), ["main.reb"])
        XCTAssertEqual(try read("main.reb"), "print 2")
        XCTAssertEqual(try read("words.txt"), "words")
        XCTAssertThrowsError(try read("gone.txt"))
    }

    func testWhatIsFetchedStandsInTheAppsFolderOnlyWhenItIsPutThere() throws {
        standIn.give(start: "one-0", list: "aa main.reb\n", files: ["main.reb": "print 1"])
        try server.stand(server.fetch())
        standIn.give(start: "one-1", list: "a2 main.reb\n", files: ["main.reb": "print 2"])

        let fetched = try server.fetch()

        XCTAssertEqual(try read("main.reb"), "print 1")
        try server.stand(fetched)
        XCTAssertEqual(try read("main.reb"), "print 2")
    }

    func testAFileDeletedAfterItWasListedIsNotThereAndIsAskedForNextTime() throws {
        standIn.give(start: "one-0", list: "aa main.reb\nbb gone.txt\n", files: ["main.reb": "print 1"])
        try server.stand(server.fetch())
        XCTAssertThrowsError(try read("gone.txt"))
        standIn.give(start: "one-1", list: "aa main.reb\nbb gone.txt\n", files: ["gone.txt": "back"])

        try server.stand(server.fetch())

        XCTAssertEqual(standIn.filesAsked(), ["gone.txt"])
        XCTAssertEqual(try read("gone.txt"), "back")
    }

    func testWithNoServerThereTheCarriedAppIsTheOneToRun() throws {
        standIn.end()
        let app = try JSONDecoder().decode(CarriedApp.self, from: Data(#"{"entry":"main.reb"}"#.utf8))

        XCTAssertNil(server.serve(app))
    }

    func testTheAppServedHasTheCarriedOnesEntryAndTheFetchedFiles() throws {
        standIn.give(start: "one-0", list: "aa main.reb\n", files: ["main.reb": "print 1"])
        let app = try JSONDecoder().decode(CarriedApp.self, from: Data(#"{"entry":"main.reb","colour":"1.2.3"}"#.utf8))

        let served = try XCTUnwrap(server.serve(app))

        XCTAssertEqual(served.colour, "1.2.3")
        XCTAssertEqual(try served.entrySource(), "print 1")
    }

    @MainActor
    func testAProblemIsHeardAndSoIsAChangeWhichEndsTheListening() throws {
        standIn.give(start: "one-0", list: "", files: [:])
        try server.stand(server.fetch())
        let problem = expectation(description: "the problem is heard")
        let told = server.$problem.sink { if $0 == "main.reb does not load:\n** near: [" { problem.fulfill() } }
        defer { told.cancel() }
        let startsAgain = expectation(description: "the app is told to start again, once")
        server.listen { startsAgain.fulfill() }

        standIn.showProblem("main.reb does not load:\n** near: [")
        wait(for: [problem], timeout: 15)
        standIn.give(start: "one-1", list: "", files: [:])

        wait(for: [startsAgain], timeout: 15)
    }

    @MainActor
    func testAChangeMadeWhileTheFilesWereFetchedIsHeardAsSoonAsItListens() throws {
        standIn.give(start: "one-0", list: "", files: [:])
        try server.stand(server.fetch())
        standIn.give(start: "one-1", list: "", files: [:])
        let startsAgain = expectation(description: "the app is told to start again")

        server.listen { startsAgain.fulfill() }

        wait(for: [startsAgain], timeout: 15)
    }

    func testAnAppNobodyDebugsHasNoEditorsPage() {
        standIn.give(start: "one-0", list: "", files: [:])

        XCTAssertNil(server.openEditorsPage())
    }

    func testTheEditorsMessagesAreGivenInOrderAndTheScriptIsLetGoWhenTheServerIsLost() throws {
        standIn.give(start: "one-0", list: "", files: [
            "jebol-dev/debugged": "page-1\n/home/ann/notes\n/mnt/notes",
            "jebol-dev/editor?page=page-1": "data: {\"seq\":1}\n\nevent: begin\ndata: ready\n\ndata: {\"seq\":2}\n\n"])
        let page = try XCTUnwrap(server.openEditorsPage())
        XCTAssertEqual(page.folders, "/home/ann/notes\n/mnt/notes")
        let lost = expectation(description: "the script is let go")
        var given: [String] = []

        page.begin { message in
            given.append(String(decoding: message, as: UTF8.self))
            if given.count == 4 { lost.fulfill() }
        }

        wait(for: [lost], timeout: 15)
        XCTAssertEqual(given, [#"{"seq":1}"#, "", #"{"seq":2}"#,
                               #"{"type":"request","seq":0,"command":"disconnect"}"#])
    }

    func testAnEditorsPageThatNeverAnswersLetsTheScriptBegin() throws {
        standIn.give(start: "one-0", list: "", files: ["jebol-dev/debugged": "page-1\n/home/ann/notes"])
        let page = try XCTUnwrap(server.openEditorsPage())
        let begun = expectation(description: "the script may begin")

        page.begin { message in if message.isEmpty { begun.fulfill() } }

        wait(for: [begun], timeout: 15)
    }

    func testEventsAreReadHoweverTheirBytesArrive() {
        let written = ": listening\n\nevent: problem\ndata: main.reb does not load:\ndata: ** near: é[\n\nevent: start-again\ndata: changed\n\n"
        var events = DevServerEvents()
        var heard: [DevServerEvent] = []

        for byte in Data(written.utf8) { heard += events.take(Data([byte])) }

        XCTAssertEqual(heard, [.problem("main.reb does not load:\n** near: é["), .startAgain])
        var atOnce = DevServerEvents()
        XCTAssertEqual(atOnce.take(Data(written.utf8)), heard)
    }
}
