import XCTest
import JebolEngine
@testable import JebolRuntime

struct ParityScene: Decodable {
    let name: String
    let rebol: String
    let fewestColours: Int
    let insideAShapeAllowance: Int

    private enum CodingKeys: String, CodingKey {
        case name, rebol, fewestColours = "fewest-colours", insideAShapeAllowance = "inside-a-shape-allowance"
    }
}

struct ParityScenes: Decodable {
    let wide: Int
    let high: Int
    let scenes: [ParityScene]

    static let carried: ParityScenes = {
        let bundle = Bundle(for: RenderingTests.self)
        let url = bundle.url(forResource: "parity-scenes", withExtension: "json")!
        return try! JSONDecoder().decode(ParityScenes.self, from: Data(contentsOf: url))
    }()

    func scene(_ name: String) -> ParityScene {
        scenes.first { $0.name == name }!
    }

    static func reference(_ name: String) -> RenderedPixels {
        let bundle = Bundle(for: RenderingTests.self)
        let bytes = [UInt8](try! Data(contentsOf: bundle.url(forResource: name, withExtension: "rgba")!))
        func number(_ at: Int) -> Int { bytes[at..<(at + 4)].reduce(0) { $0 << 8 | Int($1) } }
        return RenderedPixels(wide: number(0), high: number(4), rgba: Array(bytes[8...]))
    }
}

struct PixelAgreement {
    static let channelAllowanceOnAnEdge = 24
    static let mostEdgePixelsThatMayDiffer = 0.025

    let insideAShape: Int
    let onAnEdge: Int
    let compared: Int

    var edgeShare: Double { compared == 0 ? 0 : Double(onAnEdge) / Double(compared) }

    static func between(_ one: RenderedPixels, _ other: RenderedPixels, insideAShapeAllowance: Int) -> PixelAgreement {
        guard one.wide == other.wide, one.high == other.high else {
            let every = max(one.wide * one.high, other.wide * other.high)
            return PixelAgreement(insideAShape: every, onAnEdge: every, compared: every)
        }
        var inside = 0
        var edge = 0
        for down in 0..<one.high {
            for across in 0..<one.wide {
                if isSameColour(one, other, across, down, insideAShapeAllowance) { continue }
                if isInsideAShape(one, across, down) && isInsideAShape(other, across, down) {
                    inside += 1
                } else if !isSameColour(one, other, across, down, channelAllowanceOnAnEdge) {
                    edge += 1
                }
            }
        }
        return PixelAgreement(insideAShape: inside, onAnEdge: edge, compared: one.wide * one.high)
    }

    private static func isSameColour(_ one: RenderedPixels, _ other: RenderedPixels,
                                     _ across: Int, _ down: Int, _ allowance: Int) -> Bool {
        let here = one.rgb(across: across, down: down)
        let there = other.rgb(across: across, down: down)
        return abs(here.red - there.red) <= allowance && abs(here.green - there.green) <= allowance
            && abs(here.blue - there.blue) <= allowance
    }

    private static func isInsideAShape(_ picture: RenderedPixels, _ across: Int, _ down: Int) -> Bool {
        let middle = picture.rgb(across: across, down: down)
        for downBy in -1...1 {
            for acrossBy in -1...1 {
                let neighbourAcross = across + acrossBy
                let neighbourDown = down + downBy
                if neighbourAcross < 0 || neighbourDown < 0 || neighbourAcross >= picture.wide
                    || neighbourDown >= picture.high { continue }
                if picture.rgb(across: neighbourAcross, down: neighbourDown) != middle { return false }
            }
        }
        return true
    }
}

extension RenderedPixels {
    var colourCount: Int {
        var seen = Set<Int>()
        for at in stride(from: 0, to: rgba.count, by: 4) {
            seen.insert(Int(rgba[at]) << 16 | Int(rgba[at + 1]) << 8 | Int(rgba[at + 2]))
        }
        return seen.count
    }

    func isInk(across: Int, down: Int) -> Bool {
        let shown = rgb(across: across, down: down)
        return shown.red + shown.green + shown.blue < 3 * 128
    }

    var inkBounds: (left: Int, right: Int, top: Int, bottom: Int)? {
        var left = Int.max, right = -1, top = Int.max, bottom = -1
        for down in 0..<high {
            for across in 0..<wide where isInk(across: across, down: down) {
                left = min(left, across)
                right = max(right, across)
                top = min(top, down)
                bottom = max(bottom, down)
            }
        }
        return right < 0 ? nil : (left, right, top, bottom)
    }
}

final class RenderingTests: XCTestCase {
    private let renderer = PictureRenderer(font: CarriedFont.shared)

    @MainActor
    private func paintNatively(_ source: String, wide: Int = ParityScenes.carried.wide,
                               high: Int = ParityScenes.carried.high) throws -> Drawing {
        let runtime = NativeRuntime.shared
        XCTAssertTrue(runtime.reportViewport(width: wide, height: high))
        let finished = expectation(description: "the script finishes")
        var run: UInt64 = 0
        var last: Data?
        var conclusion = ""
        let token = runtime.observe { message in
            guard message.runID == run else { return }
            if message.kind == JEBOL_BRIDGE_DRAW { last = message.bytes }
            if message.kind == JEBOL_BRIDGE_FINISHED {
                conclusion = message.text
                finished.fulfill()
            }
        }
        defer { runtime.removeObserver(token) }
        run = try runtime.submit(source)
        wait(for: [finished], timeout: 20)
        XCTAssertEqual(conclusion, "PRODUCED_VALUE")
        return try Drawing.decode(try XCTUnwrap(last, "the script painted nothing"))
    }

    @MainActor
    private func render(_ source: String, wide: Int = 100, high: Int = 100, scale: Int = 1) throws -> RenderedPixels {
        renderer.renderOnWhite(try paintNatively(source, wide: wide, high: high), scale: scale)
    }

    func testTheAppCarriesTheFontJebolMeasuresWith() {
        XCTAssertEqual(CarriedFont.shared.postScriptName, "NotoSans-Regular")
    }

    @MainActor
    func testEachShapeSceneAgreesWithJava2DsReferenceWithinTheAgreedPixelBound() throws {
        for name in ["gob-panels", "draw-block", "stroked-curves", "see-through-colours"] {
            let scene = ParityScenes.carried.scene(name)
            let painted = renderer.renderOnWhite(try paintNatively(scene.rebol), scale: 1)
            XCTAssertGreaterThanOrEqual(painted.colourCount, scene.fewestColours,
                                        "\(name): a blank surface would agree with a blank reference")
            let found = PixelAgreement.between(painted, ParityScenes.reference(name),
                                               insideAShapeAllowance: scene.insideAShapeAllowance)
            XCTAssertEqual(found.insideAShape, 0,
                           "\(name): a pixel away from any edge differs, so Core Graphics ran an instruction differently")
            XCTAssertLessThanOrEqual(found.edgeShare, PixelAgreement.mostEdgePixelsThatMayDiffer, "\(name)")
        }
    }

    @MainActor
    func testACentredLabelsInkIsInTheMiddleOfItsGob() throws {
        let shown = renderer.renderOnWhite(try paintNatively(ParityScenes.carried.scene("a-centred-label").rebol), scale: 1)
        let ink = try XCTUnwrap(shown.inkBounds, "some ink was written")
        XCTAssertEqual(Double(ink.left + ink.right) / 2, 170, accuracy: 2, "across, the gob's middle being 20 + 150")
        XCTAssertEqual(Double(ink.top + ink.bottom) / 2, 110, accuracy: 4, "down, the gob's middle being 10 + 100")
    }

    @MainActor
    func testAFixedWidthFontWritesNarrowLettersAsWideAsWideOnes() throws {
        let inkOf = { (scene: String) in
            try XCTUnwrap(self.renderer.renderOnWhite(
                try self.paintNatively(ParityScenes.carried.scene(scene).rebol), scale: 1).inkBounds, "some ink was written")
        }
        let narrow = try inkOf("narrow-letters-in-the-fixed-width-font")
        let wide = try inkOf("wide-letters-in-the-fixed-width-font")
        XCTAssertEqual(narrow.left, wide.left)
        XCTAssertEqual(narrow.right, wide.right)
        XCTAssertEqual(CarriedFont.fixedWidth.postScriptName, "NotoSansMono-Regular")
    }

    @MainActor
    func testTheAppsFootprintInTheSimulatorWhileDrawingEachSceneTwentyTimesIsRecorded() throws {
        let before = try footprint()
        var highest = before
        for _ in 0..<20 {
            for name in ["gob-panels", "draw-block", "stroked-curves", "see-through-colours", "a-centred-label"] {
                _ = renderer.renderOnWhite(try paintNatively(ParityScenes.carried.scene(name).rebol), scale: 2)
                highest = max(highest, try footprint())
            }
        }
        NotificationCenter.default.post(name: UIApplication.didReceiveMemoryWarningNotification, object: nil)
        let afterWarning = try footprint()
        let megabytes = { (bytes: UInt64) in String(format: "%.1f MB", Double(bytes) / 1_048_576) }
        print("simulator footprint: \(megabytes(before)) before drawing, \(megabytes(highest)) at most while drawing, "
              + "\(megabytes(afterWarning)) after a memory warning")
        XCTAssertLessThan(highest, 1_073_741_824, "the simulator's footprint while drawing stays under a gigabyte")
    }

    private func footprint() throws -> UInt64 {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let status = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        guard status == KERN_SUCCESS else { throw NSError(domain: "task_info", code: Int(status)) }
        return info.phys_footprint
    }

    @MainActor
    func testAMemoryWarningDropsTheFontsFacesAndTheLabelIsWrittenTheSameFromFacesMadeAgain() throws {
        let label = try paintNatively(ParityScenes.carried.scene("a-centred-label").rebol)
        let before = renderer.renderOnWhite(label, scale: 1)
        XCTAssertGreaterThan(CarriedFont.shared.facesHeld, 0, "writing the label made a face")

        NotificationCenter.default.post(name: UIApplication.didReceiveMemoryWarningNotification, object: nil)

        XCTAssertEqual(CarriedFont.shared.facesHeld, 0, "the warning dropped every face")
        let after = renderer.renderOnWhite(label, scale: 1)
        XCTAssertGreaterThan(CarriedFont.shared.facesHeld, 0, "writing it again made a face again")
        XCTAssertNotNil(after.inkBounds)
        XCTAssertEqual(after.rgba, before.rgba, "the faces made again write the label pixel for pixel as before")
        let paintedAgain = try paintNatively(ParityScenes.carried.scene("a-centred-label").rebol)
        XCTAssertEqual(renderer.renderOnWhite(paintedAgain, scale: 1).rgba, before.rgba,
                       "the engine, collected by the warning, paints the label as before")
    }

    @MainActor
    func testALabelSpacedBy10SpreadsItsSixLetters50WiderStillCentred() throws {
        let plain = try XCTUnwrap(renderer.renderOnWhite(
            try paintNatively(ParityScenes.carried.scene("a-centred-label").rebol), scale: 1).inkBounds)
        let spaced = try XCTUnwrap(renderer.renderOnWhite(
            try paintNatively(ParityScenes.carried.scene("a-centred-label-spaced-by-10").rebol), scale: 1).inkBounds)
        XCTAssertTrue((47...53).contains((spaced.right - spaced.left) - (plain.right - plain.left)))
        XCTAssertEqual(Double(spaced.left + spaced.right) / 2, 165, accuracy: 2)
    }

    @MainActor
    func testALabelTooLongForItsGobWrapsInsideItOntoMoreThanOneLine() throws {
        let shown = renderer.renderOnWhite(
            try paintNatively(ParityScenes.carried.scene("a-label-too-long-for-its-gob").rebol), scale: 1)
        let ink = try XCTUnwrap(shown.inkBounds)
        XCTAssertLessThanOrEqual(ink.right, 320, "the ink stays inside the gob, whose right edge is 20 + 300")
        XCTAssertGreaterThan(ink.bottom - ink.top, 30, "the ink runs over more than one 20-point line")
    }

    @MainActor
    func testAWhiteLabelsShadowIsTheOnlyInkOnWhite() throws {
        let shown = renderer.renderOnWhite(
            try paintNatively(ParityScenes.carried.scene("a-white-label-with-a-shadow").rebol), scale: 1)
        var inked = 0
        for down in 0..<60 { for across in 0..<200 where shown.isInk(across: across, down: down) { inked += 1 } }
        XCTAssertGreaterThan(inked, 50)
    }

    @MainActor
    func testAPicturesOctetsAreRedGreenBlueThenAlphaTheRightWayUp() throws {
        let shown = try render("""
            held: make image! reduce [2x2 #{FF000000FF000000FFFFFFFF}]
            g: make gob! [size: 100x100] g/draw: compose [image (held) 0x0 40x40] view/no-wait g 1
            """)
        XCTAssertTrue(shown.rgb(across: 5, down: 5) == (255, 0, 0))
        XCTAssertTrue(shown.rgb(across: 35, down: 5) == (0, 255, 0))
        XCTAssertTrue(shown.rgb(across: 5, down: 35) == (0, 0, 255))
        XCTAssertTrue(shown.rgb(across: 35, down: 35) == (255, 255, 255))
        XCTAssertTrue(shown.rgb(across: 60, down: 60) == (255, 255, 255), "nothing is drawn past the picture")
    }

    @MainActor
    func testAPicturesHalfSeenThroughPixelBlendsWithWhatIsBeneath() throws {
        let shown = try render("""
            held: make image! reduce [1x1 #{FF0000} #{80}]
            g: make gob! [size: 100x100] g/draw: compose [image (held) 0x0 20x20] view/no-wait g 1
            """)
        let blended = shown.rgb(across: 10, down: 10)
        XCTAssertEqual(blended.red, 255)
        XCTAssertEqual(blended.green, 127, accuracy: 2)
        XCTAssertEqual(blended.blue, 127, accuracy: 2)
    }

    @MainActor
    func testAColourHalfSeenThroughBlendsWithWhatIsBeneath() throws {
        let shown = try render("""
            g: make gob! [size: 100x100] g/draw: [pen off fill-pen 255.0.0.128 box 0x0 50x50] view/no-wait g 1
            """)
        let blended = shown.rgb(across: 25, down: 25)
        XCTAssertEqual(blended.red, 255)
        XCTAssertEqual(blended.green, 127, accuracy: 2)
        XCTAssertEqual(blended.blue, 127, accuracy: 2)
    }

    @MainActor
    func testTheFillRuleDecidesWhetherAStarsMiddleIsInside() throws {
        let star = "polygon 50x0 79x90 2x35 98x35 21x90"
        let evenOdd = try render("""
            g: make gob! [size: 100x100] g/draw: [fill-rule even-odd pen off fill-pen 255.0.0 \(star)] view/no-wait g 1
            """)
        let nonZero = try render("""
            g: make gob! [size: 100x100] g/draw: [fill-rule non-zero pen off fill-pen 255.0.0 \(star)] view/no-wait g 1
            """)
        XCTAssertTrue(evenOdd.rgb(across: 50, down: 50) == (255, 255, 255))
        XCTAssertTrue(nonZero.rgb(across: 50, down: 50) == (255, 0, 0))
        XCTAssertTrue(evenOdd.rgb(across: 50, down: 10) == (255, 0, 0), "a point of the star is inside either way")
    }

    @MainActor
    func testAPointIsTwoBackingPixelsOnAScreenOfScaleTwo() throws {
        let shown = try render("""
            g: make gob! [size: 100x100] g/draw: [pen off fill-pen 0.0.255 box 0x0 10x10] view/no-wait g 1
            """, scale: 2)
        XCTAssertEqual(shown.wide, 200)
        XCTAssertTrue(shown.rgb(across: 19, down: 19) == (0, 0, 255))
        XCTAssertTrue(shown.rgb(across: 20, down: 20) == (255, 255, 255))
    }

    @MainActor
    func testATransformedGobIsPaintedWhereItsTransformPutsIt() throws {
        let shown = try render("""
            g: make gob! [size: 100x100] g/draw: [pen off translate 50x50 fill-pen 0.0.255 box 0x0 10x10] view/no-wait g 1
            """)
        XCTAssertTrue(shown.rgb(across: 5, down: 5) == (255, 255, 255))
        XCTAssertTrue(shown.rgb(across: 55, down: 55) == (0, 0, 255))
    }

    @MainActor
    func testAClipKeepsPaintInsideIt() throws {
        let shown = try render("""
            g: make gob! [size: 100x100] g/draw: [pen off clip 10x10 40x40 fill-pen 0.0.255 box 0x0 100x100] view/no-wait g 1
            """)
        XCTAssertTrue(shown.rgb(across: 20, down: 20) == (0, 0, 255))
        XCTAssertTrue(shown.rgb(across: 60, down: 60) == (255, 255, 255))
    }

    @MainActor
    func testAGobBecomesAnImageThroughCoreGraphics() throws {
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
        run = try runtime.submit("""
            g: make gob! [size: 20x10]
            g/draw: [pen off fill-pen 0.0.255 box 0x0 10x10]
            img: to image! g
            reduce [img/size pick img 1 pick img 20]
            """)
        wait(for: [finished], timeout: 20)
        XCTAssertEqual(result, "[20x10 0.0.255.255 255.255.255.255]")
    }

    func testAColourIsReadAsThePageWritesIt() {
        XCTAssertEqual(DrawingColour(css: "#c86432"), DrawingColour(red: 200, green: 100, blue: 50, alpha: 1))
        XCTAssertEqual(DrawingColour(css: "rgba(1,2,3,0.5)"), DrawingColour(red: 1, green: 2, blue: 3, alpha: 0.5))
        XCTAssertNil(DrawingColour(css: "red"))
    }

    func testAnUnknownCallIsRefusedRatherThanSkipped() {
        let unknown = Data("""
            {"wide":1,"high":1,"paint":[{"type":"sound","clip":{"across":0,"down":0,"wide":1,"high":1},
            "clip-shape":[],"opacity":255,"transform":[1,0,0,1,0,0]}]}
            """.utf8)
        XCTAssertThrowsError(try Drawing.decode(unknown))
    }
}
