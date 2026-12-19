import XCTest
import JebolEngine
@testable import JebolRuntime

final class ImageCodecTests: XCTestCase {
    private let onePixelPng = "#{89504E470D0A1A0A0000000D49484452000000010000000108060000001F15C4890000000D"
        + "49444154789C63E01291D3000000CD00656A9984420000000049454E44AE426082}"

    @MainActor
    private func result(of source: String) -> String {
        let runtime = NativeRuntime.shared
        let model = RuntimeModel(runtime: runtime)
        let finished = expectation(description: "the script finishes")
        let token = runtime.observe { message in
            if message.runID == model.runID && message.kind == JEBOL_BRIDGE_FINISHED { finished.fulfill() }
        }
        defer { runtime.removeObserver(token) }
        model.source = source
        model.foreground()
        wait(for: [finished], timeout: 15)
        return model.result
    }

    @MainActor
    func testAPngWithSeeThroughPixelsDecodesToItsStraightColours() {
        XCTAssertEqual(result(of: "p: image/load/as \(onePixelPng) 'png reduce [p/size p/1]"),
                       "[1x1 10.20.30.40]")
    }

    @MainActor
    func testPngAndTiffGiveBackExactlyTheImageTheyWereGiven() {
        XCTAssertEqual(result(of: """
            i: make image! 2x2 i/1: 200.100.50.128 i/4: 1.2.3
            j: image/load/as image/save/as none i 'png 'png
            k: image/load/as image/save/as none i 'tiff 'tiff
            reduce [j/size j/1 j/4 k/1 = i/1 k/4 = i/4]
            """), "[2x2 200.100.50.128 1.2.3.255 #(true) #(true)]")
    }

    @MainActor
    func testJpegKeepsTheSizeAndRoughlyTheColour() {
        XCTAssertEqual(result(of: """
            i: make image! [8x8 200.40.40]
            j: image/load/as image/save/as none i 'jpeg 'jpeg
            reduce [j/size (abs j/1/1 - 200) < 8 (abs j/1/2 - 40) < 8 j/1/4]
            """), "[8x8 #(true) #(true) 255]")
    }

    @MainActor
    func testBitmapsAndGifsAreTheCoresOwn() {
        XCTAssertEqual(result(of: """
            i: make image! [2x1 9.8.7]
            g: image/load/as image/save/as none i 'gif 'gif
            reduce [copy/part image/save/as none i 'bmp 2 g/size g/1]
            """), "[#{424D} 2x1 9.8.7.255]")
    }

    @MainActor
    func testAFormatTheHostCannotWriteIsNoCodec() {
        XCTAssertEqual(result(of: "e: try [image/save/as none make image! 1x1 'webp] e/id"), "no-codec")
    }
}
