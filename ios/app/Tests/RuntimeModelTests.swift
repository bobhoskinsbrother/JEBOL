import OSLog
import XCTest
import JebolEngine
@testable import JebolRuntime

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
    func testShownGobArrivesAsTheRunsPictureOnTheMainThread() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let finished = expectation(description: "the shown gob arrives as the run's picture")
        XCTAssertTrue(runtime.reportViewport(width: 320, height: 240))
        let token = runtime.observe { message in
            if message.runID == model.runID && message.kind == JEBOL_BRIDGE_FINISHED {
                XCTAssertTrue(Thread.isMainThread)
                let picture = model.picture
                XCTAssertNotNil(picture)
                XCTAssertEqual(picture?.runID, model.runID)
                let drawing = picture.flatMap {
                    try? JSONSerialization.jsonObject(with: $0.bytes) as? [String: Any]
                }
                XCTAssertEqual(drawing?["wide"] as? Int, 320)
                XCTAssertEqual(drawing?["high"] as? Int, 240)
                XCTAssertFalse((drawing?["paint"] as? [Any] ?? []).isEmpty)
                XCTAssertTrue(picture?.text.contains("Grüße 🙂") ?? false)
                XCTAssertEqual(model.drawing?.wide, 320)
                let written = model.drawing?.paint.compactMap { call -> String? in
                    if case .text(_, let text) = call { return text.lines.flatMap(\.pieces).map(\.text).joined() }
                    return nil
                }
                XCTAssertEqual(written, ["Grüße 🙂"])
                finished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        model.source = "view/no-wait make gob! [size: 100x40 text: {Grüße 🙂}] 1"
        model.foreground()
        wait(for: [finished], timeout: 15)
        model.source = "1"
        model.foreground()
        XCTAssertNil(model.picture)
        XCTAssertNil(model.drawing)
    }

    @MainActor
    func testOlderRunsLatePictureCannotReplaceTheNewRunsPicture() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let oldPaintedLate = expectation(description: "the stopped run paints after the new run has started")
        let newFinished = expectation(description: "the new run keeps no picture of the old one")
        XCTAssertTrue(runtime.reportViewport(width: 320, height: 240))
        var oldRun: UInt64?
        var switched = false
        let token = runtime.observe { message in
            if message.runID == oldRun && message.kind == JEBOL_BRIDGE_OUTPUT && message.text.contains("computing") {
                XCTAssertNil(model.picture)
                model.source = "print {no-picture}"
                model.foreground()
                switched = true
            }
            if message.runID == oldRun && message.kind == JEBOL_BRIDGE_DRAW {
                XCTAssertTrue(switched)
                oldPaintedLate.fulfill()
            }
            if message.runID == model.runID && message.runID != oldRun && message.kind == JEBOL_BRIDGE_FINISHED {
                XCTAssertNil(model.picture)
                newFinished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        model.source = "view/no-wait make gob! [size: 50x50 color: 1.2.3] print {computing} forever []"
        model.foreground()
        oldRun = model.runID
        wait(for: [oldPaintedLate, newFinished], timeout: 15, enforceOrder: true)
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

    @MainActor
    func testATcpServerAndClientInOneRunPrintWhatR3Prints() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let finished = expectation(description: "the echo exchange finishes")
        let token = runtime.observe { message in
            if message.runID == model.runID && message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        model.source = """
            server-saw: copy [] accepted-saw: copy [] client-saw: copy []
            server: open tcp://:0
            port-number: query server 'local-port
            server/awake: func [event /local accepted] [
                append server-saw to word! event/type
                if event/type = 'accept [
                    accepted: first event/port
                    accepted/awake: func [event] [
                        append accepted-saw to word! event/type
                        switch event/type [
                            read [write event/port join "echo: " to string! event/port/data]
                            wrote [close event/port true]
                        ]
                        false
                    ]
                    read accepted
                ]
                false
            ]
            client: open join tcp://127.0.0.1: port-number
            client/awake: func [event] [
                append client-saw to word! event/type
                switch event/type [
                    lookup [open event/port]
                    connect [write event/port "hello"]
                    wrote [read event/port]
                    read [append client-saw to string! event/port/data close event/port return true]
                ]
                false
            ]
            wait [client 10]
            close server
            reduce ['server server-saw 'accepted accepted-saw 'client client-saw]
            """
        model.foreground()
        wait(for: [finished], timeout: 30)
        XCTAssertEqual(model.result,
                       #"[server [accept] accepted [read wrote] client [lookup connect wrote read "echo: hello"]]"#)
    }

    @MainActor
    func testHostNamesThatAreNotAsciiConvertAsABrowserConvertsThem() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let finished = expectation(description: "the conversions finish")
        let token = runtime.observe { message in
            if message.runID == model.runID && message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        model.source = """
            collect [foreach name [
                {bücher.de} {BÜCHER.de} {münchen.de} {faß.de} {r3---sn.bücher.de} {bücher.de.} {bücher。de}
                {bü cher.de}
            ] [keep ascii-host name]]
            """
        model.foreground()
        wait(for: [finished], timeout: 15)
        XCTAssertEqual(model.result, #"["xn--bcher-kva.de" "xn--bcher-kva.de" "xn--mnchen-3ya.de" "xn--fa-hia.de" "#
                       + #""r3---sn.xn--bcher-kva.de" "xn--bcher-kva.de." "xn--bcher-kva.de" "bü cher.de"]"#)
    }

    @MainActor
    func testWhatAScriptPrintsGoesToTheUnifiedLog() throws {
        let marker = "logged-\(UUID().uuidString)"
        let logged = try logOfRunning("print {\(marker)}").map(\.composedMessage)
        XCTAssertTrue(logged.contains { $0.contains(marker) }, "the unified log held \(logged)")
    }

    @MainActor
    func testAnErrorThatEndsAScriptIsAnErrorInTheUnifiedLogAfterWhatItHadPrinted() throws {
        let logged = try logOfRunning("prin {before} do make error! {it broke}")
        XCTAssertEqual(logged.first?.composedMessage, "before")
        let failure = try XCTUnwrap(logged.last)
        XCTAssertTrue(failure.composedMessage.contains("it broke"), failure.composedMessage)
        XCTAssertEqual(failure.level, .error)
        XCTAssertEqual(logged.count, 2)
    }

    @MainActor
    func testAScriptThatQuitsOrEndsWithAValueLogsNoError() throws {
        XCTAssertEqual(try logOfRunning("quit/return 3").count, 0)
        XCTAssertEqual(try logOfRunning("{a value}").count, 0)
    }

    @MainActor
    func testStartingAgainStopsTheScriptClosesWhatItLeftOpenAndOnlyThenReadsTheNewOne() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let busy = expectation(description: "the first script is running")
        let finished = expectation(description: "the script read afterwards runs")
        var order: [String] = []
        var ending: String?
        var first: UInt64?
        let token = runtime.observe { message in
            if message.kind == JEBOL_BRIDGE_OUTPUT && message.text.contains("busy") { busy.fulfill() }
            if message.kind == JEBOL_BRIDGE_OUTPUT && message.text.contains("closed") { order.append("closed") }
            guard message.kind == JEBOL_BRIDGE_FINISHED else { return }
            if message.runID == first {
                ending = message.text
            } else if message.runID == model.runID {
                finished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        model.source = """
            sys/make-scheme [
                name: 'spoken title: "Says when it closes"
                actor: [open: func [port][port/state: true port] close: func [port][print {closed} port]]
            ]
            port: open spoken://here print {busy} forever [wait 1]
            """
        model.resumePlace = "/somewhere"
        model.foreground()
        first = model.runID
        wait(for: [busy], timeout: 15)

        model.startAgain {
            XCTAssertFalse(model.isRunning)
            order.append("read")
            return "6 * 7"
        }

        XCTAssertEqual(order, [])
        wait(for: [finished], timeout: 15)
        XCTAssertEqual(order, ["closed", "read"])
        XCTAssertEqual(ending, "CANCELLED")
        XCTAssertEqual(model.result, "42")
        XCTAssertEqual(model.place, "")
    }

    @MainActor
    func testStartingAgainAfterTheScriptHasEndedRunsTheNewOneAtOnce() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let ended = expectation(description: "the first script ends")
        let finished = expectation(description: "the second script ends")
        var first: UInt64?
        let token = runtime.observe { message in
            guard message.kind == JEBOL_BRIDGE_FINISHED, message.runID == model.runID else { return }
            (message.runID == first ? ended : finished).fulfill()
        }
        defer { runtime.removeObserver(token) }
        model.foreground()
        first = model.runID
        wait(for: [ended], timeout: 15)

        model.startAgain { "6 * 7" }

        wait(for: [finished], timeout: 15)
        XCTAssertEqual(model.result, "42")
    }

    @MainActor
    private func logOfRunning(_ source: String) throws -> [OSLogEntryLog] {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let started = Date()
        let finished = expectation(description: "the script finishes")
        let token = runtime.observe { message in
            if message.runID == model.runID && message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        model.source = source
        model.foreground()
        wait(for: [finished], timeout: 15)
        return try scriptEntries(since: started)
    }

    @MainActor
    func testAFieldThatHidesItsTextAsksForASecureKeyboardUntilItShowsIt() {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let surface = SurfaceView(frame: .zero)
        let finished = expectation(description: "the field was focused, shown and hidden again")
        var secure: [Bool] = []
        let token = runtime.observe { message in
            guard message.runID == model.runID else { return }
            if message.kind == JEBOL_BRIDGE_TYPING && message.text != "release" {
                surface.typing = model.typing
                secure.append(surface.isSecureTextEntry)
            }
            if message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        model.source = """
            w: view/no-wait [pass: password-field] \
            pass: w/pane/1/data \
            while [not in pass/facets 'text-edit] [pass: pass/gob/pane/1/data] \
            focus pass set-face/field pass false 'hidden set-face/field pass true 'hidden 1
            """
        model.foreground()
        wait(for: [finished], timeout: 15)
        XCTAssertEqual(model.result, "1")
        XCTAssertEqual(secure, [true, false, true])
    }
}
