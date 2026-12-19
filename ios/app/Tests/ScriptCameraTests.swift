import AVFoundation
import XCTest
import JebolEngine
@testable import JebolRuntime

final class ScriptCameraTests: XCTestCase {
    func testAFrameIsTurnedFromBlueGreenRedIntoRedGreenBlueSkippingTheRowsPadding() {
        let padded: [UInt8] = [3, 2, 1, 9, 30, 20, 10, 9, 0, 0, 0, 0]
        let converted = padded.withUnsafeBufferPointer { bytes in
            ScriptCamera.redGreenBlueAlpha(fromBlueGreenRedAlpha: bytes.baseAddress!, wide: 2, high: 1, rowBytes: 12)
        }
        XCTAssertEqual(converted, [1, 2, 3, 255, 10, 20, 30, 255])
    }

    func testTheSizeAskedForChoosesTheNearestPreset() {
        XCTAssertEqual(ScriptCamera.preset(wide: 0, high: 0).1, 1280)
        XCTAssertEqual(ScriptCamera.preset(wide: 640, high: 480).1, 640)
        XCTAssertEqual(ScriptCamera.preset(wide: 320, high: 240).1, 640)
        XCTAssertEqual(ScriptCamera.preset(wide: 3840, high: 2160).2, 1080)
    }

    func testEachPositionIsAFacingTheEngineReads() {
        XCTAssertEqual(ScriptCamera.facing(.front), "front")
        XCTAssertEqual(ScriptCamera.facing(.back), "back")
        XCTAssertEqual(ScriptCamera.facing(.unspecified), "external")
        XCTAssertEqual(ScriptCamera.list([]), "")
    }

    @MainActor
    func testTheSimulatorListsNoCameraAndOpensNone() throws {
        XCTAssertEqual(try result(of: "query camera:// 'devices"), "[]")
        XCTAssertEqual(try result(of: "e: try [read camera://] e/id"), "cannot-open")
    }

    func testAnAppThatDeclaresNoCameraIsRefusedBeforeIOSIsAskedWhichWouldEndIt() {
        var answered: HostAnswer?

        ScriptCamera.shared.open("1\n1\n640\n480\n30", declared: [:]) { answered = $0 }

        guard case .refused(let reason) = answered else { return XCTFail("answered \(String(describing: answered))") }
        XCTAssertTrue(reason.contains("does not declare camera"), reason)
        XCTAssertNotNil(Bundle.main.infoDictionary?["NSCameraUsageDescription"] as? String,
                        "JEBOL's own app declares the camera, so its scripts are asked about it")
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
