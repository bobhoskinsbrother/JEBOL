import OSLog
import XCTest
import UIKit
import JebolEngine
@testable import JebolRuntime

final class NativeBridgeTests: XCTestCase {
    func testCopiesBytesBeforeReturningAndDeliversOnMainThread() {
        let received = expectation(description: "copied native bytes arrive on the main thread")
        let original: [UInt8] = [0xF0, 0x9F, 0x99, 0x82, 0, 42]
        let delivery = NativeDelivery { message in
            XCTAssertTrue(Thread.isMainThread)
            XCTAssertEqual(message.runID, 42)
            XCTAssertEqual(message.kind, JEBOL_BRIDGE_DRAW)
            XCTAssertEqual(message.bytes, Data(original))
            received.fulfill()
        }
        DispatchQueue.global().async {
            var bytes = original
            bytes.withUnsafeMutableBufferPointer { buffer in
                delivery.copyAndDispatch(runID: 42, kind: JEBOL_BRIDGE_DRAW,
                                         bytes: buffer.baseAddress, count: buffer.count)
                for index in buffer.indices { buffer[index] = 0 }
            }
        }
        wait(for: [received], timeout: 5)
    }

    func testBoundedDeliveryWakesItsProducerAndKeepsFIFOOrder() {
        let received = expectation(description: "all bounded messages arrive in order")
        received.expectedFulfillmentCount = 1000
        let produced = expectation(description: "the producer is not left waiting for capacity")
        var next = 0
        let delivery = NativeDelivery(byteLimit: 128) { message in
            XCTAssertTrue(Thread.isMainThread)
            XCTAssertEqual(message.text, String(next))
            next += 1
            received.fulfill()
        }
        DispatchQueue.global().async {
            for value in 0..<1000 {
                Array(String(value).utf8).withUnsafeBufferPointer { bytes in
                    delivery.copyAndDispatch(runID: 1, kind: JEBOL_BRIDGE_OUTPUT,
                                             bytes: bytes.baseAddress, count: bytes.count)
                }
            }
            produced.fulfill()
        }
        wait(for: [produced, received], timeout: 10)
    }

    @MainActor
    func testEvaluatesThroughTheNativeRuntimeAndReturnsOnMainThread() throws {
        let runtime = NativeRuntime.shared
        let finished = expectation(description: "the interpreter evaluates UTF-8 source")
        var run: UInt64 = 0
        var result = ""
        let token = runtime.observe { message in
            guard message.runID == run else { return }
            XCTAssertTrue(Thread.isMainThread)
            if message.kind == JEBOL_BRIDGE_RESULT { result = message.text }
            if message.kind == JEBOL_BRIDGE_FINISHED {
                XCTAssertEqual(message.text, "PRODUCED_VALUE")
                XCTAssertEqual(result, "[42 1]")
                finished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        run = try runtime.submit("reduce [6 * 7 length? {🙂}]")
        wait(for: [finished], timeout: 15)
    }

    func testWhatAScriptPrintsIsAWholeLineInTheUnifiedLogUnderTheScriptCategory() throws {
        let runtime = NativeRuntime.shared
        let finished = expectation(description: "the printing script ends")
        var run: UInt64 = 0
        let token = runtime.observe { message in
            if message.runID == run && message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        let started = Date()
        run = try runtime.submit("print {hello, log} prin {held } print {until it ends}")
        wait(for: [finished], timeout: 15)
        let store = try OSLogStore(scope: .currentProcessIdentifier)
        let scriptLines = NSPredicate(format: "subsystem == %@ AND category == %@",
                                      Bundle.main.bundleIdentifier ?? "JEBOL", "script")
        let logged = try store.getEntries(at: store.position(date: started), matching: scriptLines)
            .compactMap { ($0 as? OSLogEntryLog)?.composedMessage }
        XCTAssertEqual(logged, ["hello, log", "held until it ends"])
    }

    @MainActor
    func testMemoryWarningNotificationReachesTheRuntimeWithoutCallingJavaOnMain() {
        let runtime = NativeRuntime.shared
        let collected = expectation(description: "the runtime acknowledges a memory warning")
        let token = runtime.observe { message in
            if message.kind == JEBOL_BRIDGE_EVENT && message.text == "memory-warning" {
                XCTAssertTrue(Thread.isMainThread)
                collected.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        NotificationCenter.default.post(name: UIApplication.didReceiveMemoryWarningNotification, object: nil)
        wait(for: [collected], timeout: 15)
    }
}
