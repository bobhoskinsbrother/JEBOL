import XCTest
import UIKit
import JebolEngine
@testable import JebolRuntime

final class HostQuestionsTests: XCTestCase {
    func testAQuestionIsReadFromItsNumberKindAndText() {
        var bytes = Data([7, 1, 0, 0, 2, 0, 0, 0])
        bytes.append(Data("copied".utf8))
        let question = HostQuestion(NativeMessage(runID: 9, kind: JEBOL_BRIDGE_QUESTION, bytes: bytes))
        XCTAssertEqual(question?.runID, 9)
        XCTAssertEqual(question?.number, 263)
        XCTAssertEqual(question?.kind, JEBOL_QUESTION_CLIPBOARD_WRITE)
        XCTAssertEqual(question?.text, "copied")
    }

    func testOnlyAQuestionIsReadAsOne() {
        XCTAssertNil(HostQuestion(NativeMessage(runID: 9, kind: JEBOL_BRIDGE_OUTPUT, bytes: Data(count: 8))))
        XCTAssertNil(HostQuestion(NativeMessage(runID: 9, kind: JEBOL_BRIDGE_QUESTION, bytes: Data(count: 7))))
    }

    func testAnAnswerStartsWithItsStatus() {
        XCTAssertEqual(HostAnswer.nothing.bytes, Data([0]))
        XCTAssertEqual(HostAnswer.given("hi").bytes, Data([1]) + Data("hi".utf8))
        XCTAssertEqual(HostAnswer.refused("no").bytes, Data([2]) + Data("no".utf8))
    }

    func testAColourIsSpeltAsThreeOctetsAndReadBack() {
        let colour = HostQuestions.read(colour: "10 20 30")
        XCTAssertNotNil(colour)
        XCTAssertEqual(HostQuestions.spell(colour!), "10 20 30")
        XCTAssertEqual(HostQuestions.spell(.white), "255 255 255")
        XCTAssertNil(HostQuestions.read(colour: ""))
        XCTAssertNil(HostQuestions.read(colour: "1 2"))
    }

    @MainActor
    func testAQuestionOfAnUnknownKindIsRefused() {
        var bytes = Data([1, 0, 0, 0, 99, 0, 0, 0])
        bytes.append(Data("?".utf8))
        let question = HostQuestion(NativeMessage(runID: 1, kind: JEBOL_BRIDGE_QUESTION, bytes: bytes))!
        var answered: HostAnswer?
        HostQuestions.shared.answer(question) { answered = $0 }
        XCTAssertEqual(answered, .refused("this app cannot answer a question of kind 99"))
    }

    @MainActor
    func testAScriptWritesTheClipboardAndReadsItBack() throws {
        UIPasteboard.general.string = "before"
        XCTAssertEqual(try result(of: "write clipboard:// {from jebol} read clipboard://"), "\"from jebol\"")
        XCTAssertEqual(UIPasteboard.general.string, "from jebol")
    }

    @MainActor
    func testAScriptReadsWhatWasCopiedOutsideIt() throws {
        UIPasteboard.general.string = "from swift"
        XCTAssertEqual(try result(of: "read clipboard://"), "\"from swift\"")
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
