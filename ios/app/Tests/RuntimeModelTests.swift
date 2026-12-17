import XCTest
@testable import JebolApp

final class RuntimeModelTests: XCTestCase {
    @MainActor
    func testPrintedOutputHasABoundedScalarTailEvenForCombiningCharacters() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let finished = expectation(description: "large output is retained only as a bounded tail")
        let token = runtime.observe { message in
            if message.runID == model.runID && message.kind == JEBOL_BRIDGE_FINISHED {
                XCTAssertEqual(model.result, "1")
                XCTAssertEqual(model.output.unicodeScalars.count, 32_768)
                XCTAssertLessThanOrEqual(model.output.utf8.count, 4 * 32_768)
                finished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        model.source = "prin head insert/dup copy {} {a\u{0301}} 40000 1"
        model.foreground()
        wait(for: [finished], timeout: 15)
    }

    @MainActor
    func testOlderResultCannotReplaceTheNewRunsResult() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let oldFinished = expectation(description: "the old result is ignored")
        let newFinished = expectation(description: "the new source produces its own result")
        var oldRun: UInt64?
        let token = runtime.observe { message in
            if message.runID == oldRun && message.kind == JEBOL_BRIDGE_OUTPUT && message.text.contains("switch-now") {
                model.source = "6 * 7"
                model.foreground()
            }
            if message.runID == oldRun && message.kind == JEBOL_BRIDGE_FINISHED {
                XCTAssertEqual(model.result, "")
                oldFinished.fulfill()
            }
            if message.runID == model.runID && message.runID != oldRun && message.kind == JEBOL_BRIDGE_FINISHED {
                XCTAssertEqual(model.result, "42")
                newFinished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        model.source = "print {switch-now} 99"
        model.foreground()
        oldRun = model.runID
        wait(for: [oldFinished, newFinished], timeout: 15)
    }

    @MainActor
    func testCompletesInterruptedJobBeforeSubmittingFreshForegroundRun() throws {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let busy = expectation(description: "the headless script is computing")
        let foreground = expectation(description: "a fresh foreground interpreter completes")
        var order: [String] = []
        let token = runtime.observe { message in
            if message.kind == JEBOL_BRIDGE_OUTPUT && message.text.contains("headless-busy") {
                busy.fulfill()
            }
            if message.kind == JEBOL_BRIDGE_FINISHED && message.runID == model.runID {
                order.append("foreground")
                XCTAssertEqual(model.result, "3")
                XCTAssertEqual(order, ["unfinished", "foreground"])
                foreground.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        try model.beginJob("secret: 99 print {headless-busy} forever []") { succeeded in
            XCTAssertTrue(Thread.isMainThread)
            XCTAssertFalse(succeeded)
            order.append("unfinished")
        }
        wait(for: [busy], timeout: 15)
        model.source = "either value? 'secret [99] [1 + 2]"
        model.foreground()
        wait(for: [foreground], timeout: 15)
    }

    @MainActor
    func testBackgroundStopsComputingAndForegroundRunsCurrentSource() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let busy = expectation(description: "the foreground script is computing")
        let finished = expectation(description: "returning runs the current source")
        var stoppedRun: UInt64?
        var cancelled = false
        let token = runtime.observe { message in
            if message.kind == JEBOL_BRIDGE_OUTPUT && message.text.contains("foreground-busy") {
                busy.fulfill()
            }
            if message.kind == JEBOL_BRIDGE_FINISHED && message.runID == stoppedRun {
                cancelled = message.text == "CANCELLED"
            }
            if message.kind == JEBOL_BRIDGE_FINISHED && message.runID == model.runID && message.runID != stoppedRun {
                XCTAssertTrue(cancelled)
                XCTAssertEqual(model.result, "42")
                finished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        model.source = "print {foreground-busy} forever []"
        model.foreground()
        wait(for: [busy], timeout: 15)
        stoppedRun = model.runID
        model.background()
        model.source = "6 * 7"
        model.activate()
        wait(for: [finished], timeout: 15)
    }
}
