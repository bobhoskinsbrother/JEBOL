import CoreLocation
import XCTest

final class JebolAppUITests: XCTestCase {
    func testDisplaysNativeOnePlusTwoAndEvaluatesEditedSource() {
        let app = XCUIApplication()
        app.launch()
        let result = app.staticTexts["result"]
        XCTAssertTrue(result.waitForExistence(timeout: 15))
        expect("3", in: result)
        replaceSource(in: app, with: "6 * 7")
        app.buttons["run"].tap()
        expect("42", in: result)
        app.terminate()
    }

    func testStopAndRestartAComputingScript() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "print {busy} forever []")
        app.buttons["run"].tap()
        expect("busy\n", in: app.staticTexts["output"])
        app.buttons["stop"].tap()
        expect("CANCELLED", in: app.staticTexts["status"])
        replaceSource(in: app, with: "20 + 22")
        app.buttons["run"].tap()
        expect("42", in: app.staticTexts["result"])
        app.terminate()
    }

    func testHomeAndReturnStopOldRunAndEvaluateCurrentSource() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "print {background-busy} forever []")
        app.buttons["run"].tap()
        expect("background-busy\n", in: app.staticTexts["output"])
        replaceSource(in: app, with: "7 * 6")
        XCUIDevice.shared.press(.home)
        app.activate()
        expect("42", in: app.staticTexts["result"])
        app.terminate()
    }

    func testAShownGobIsPaintedOnTheSurfaceAtItsSize() throws {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        let surface = self.surface(in: app)
        XCTAssertTrue(surface.waitForExistence(timeout: 15))
        let before = try redShare(of: surface.screenshot().image)
        replaceSource(in: app, with: "view/no-wait make gob! [offset: 0x0 size: 60x40 color: 255.0.0] 77")
        app.buttons["run"].tap()
        expect("77", in: app.staticTexts["result"])
        let after = surface.screenshot().image
        XCTAssertEqual(before, 0)
        let expected = 60.0 * 40.0 / (Double(surface.frame.width) * Double(surface.frame.height))
        XCTAssertEqual(try redShare(of: after), expected, accuracy: expected * 0.1)
        app.terminate()
    }

    func testATapOnTheSurfaceReachesTheScriptWhereItLanded() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            window: view/no-wait make gob! [size: 300x200 color: 200.40.40] window/offset: 0x0 \
            show system/view/screen-gob \
            handle-events [name: 'heard priority: 100 handler: func [event] [\
            if event/type = 'up [print rejoin [{up-at } event/offset]] none]] \
            print {listening} do-events
            """)
        app.buttons["run"].tap()
        expectContained("listening", in: app.staticTexts["output"])
        surface(in: app).coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: 30, dy: 20)).tap()
        expectContained("up-at 30x20", in: app.staticTexts["output"])
        app.terminate()
    }

    func testTypingReachesAScriptThatAskedForTheKeyboard() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            view/no-wait make gob! [size: 300x200] \
            handle-events [name: 'heard priority: 100 handler: func [event] [\
            if event/type = 'key [print rejoin [{key } to integer! event/key]] none]] \
            show-soft-keyboard print {typing} do-events
            """)
        app.buttons["run"].tap()
        expectContained("typing", in: app.staticTexts["output"])
        app.typeText("hé")
        expectContained("key 104\nkey 233", in: app.staticTexts["output"])
        app.terminate()
    }

    func testSwipesFromTheEdgesMoveTheScriptsHistoryBackAndForward() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            view/no-wait make gob! [size: 300x200] \
            handle-events [name: 'moves priority: 100 handler: func [event] [\
            if find [back forward] event/type [print rejoin [{arrived } event/type { } mold current-place]] none]] \
            go 'second print {at-second} do-events
            """)
        app.buttons["run"].tap()
        expectContained("at-second", in: app.staticTexts["output"])
        swipe(in: app, from: 0, to: 0.7)
        expectContained("arrived back []", in: app.staticTexts["output"])
        swipe(in: app, from: 0.999, to: 0.3)
        expectContained("arrived forward [second]", in: app.staticTexts["output"])
        app.terminate()
    }

    func testLeavingAndReturningMinimisesAndRestoresAScriptWithAScreen() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            view/no-wait make gob! [size: 300x200 color: 40.160.40] \
            handle-events [name: 'seen priority: 100 handler: func [event] [\
            if find [minimize restore] event/type [print form event/type] none]] \
            print {showing} do-events
            """)
        app.buttons["run"].tap()
        expectContained("showing", in: app.staticTexts["output"])
        XCUIDevice.shared.press(.home)
        app.activate()
        expectContained("showing\nminimize\nrestore", in: app.staticTexts["output"])
        app.terminate()
    }

    func testTappingAnAlarmsBannerRunsTheAlarmsScript() {
        let app = XCUIApplication()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let rung = "rung-\(UUID().uuidString.prefix(8)).txt"
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            either exists? %\(rung) [read/string %\(rung)] [\
            write %ring.reb {write %\(rung) {rang}} \
            alarm 'ring [in 10 seconds] %ring.reb \
            system/ports/event/awake: func [event] [true] \
            print {waiting} wait [system/ports/event 60] \
            either exists? %\(rung) [read/string %\(rung)] [{unheard}]]
            """)
        app.buttons["run"].tap()
        let allow = springboard.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        expectContained("waiting", in: app.staticTexts["output"])
        XCUIDevice.shared.press(.home)
        let banner = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS 'ring'")).firstMatch
        XCTAssertTrue(banner.waitForExistence(timeout: 30))
        banner.tap()
        expectContained(#""rang""#, in: app.staticTexts["result"])
        app.terminate()
    }

    func testAPasswordIsTypedIntoTheHostsOwnHiddenField() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "reduce [request-password request-password]")
        app.buttons["run"].tap()
        let typed = app.alerts.secureTextFields["password"]
        XCTAssertTrue(typed.waitForExistence(timeout: 15))
        typed.typeText("s3cret")
        app.alerts.buttons["OK"].tap()
        XCTAssertTrue(app.alerts.secureTextFields["password"].waitForExistence(timeout: 15))
        app.alerts.buttons["Cancel"].tap()
        expect(#"["s3cret" _]"#, in: app.staticTexts["result"])
        app.terminate()
    }

    func testAColourIsChosenInTheSystemsPickerStartingAtTheOneSuggested() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "request-color/default 10.20.30")
        app.buttons["run"].tap()
        let close = app.buttons["close"]
        XCTAssertTrue(close.waitForExistence(timeout: 15))
        close.tap()
        expect("10.20.30", in: app.staticTexts["result"])
        app.terminate()
    }

    func testTheColourPickerStartsAtWhiteWithoutASuggestion() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "request-color")
        app.buttons["run"].tap()
        let close = app.buttons["close"]
        XCTAssertTrue(close.waitForExistence(timeout: 15))
        close.tap()
        expect("255.255.255", in: app.staticTexts["result"])
        app.terminate()
    }

    func testSwipingTheColourPickerAwayAnswersNone() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "reduce [request-color/default 10.20.30]")
        app.buttons["run"].tap()
        let close = app.buttons["close"]
        XCTAssertTrue(close.waitForExistence(timeout: 15))
        let sheetsTop = app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: app.frame.width / 2, dy: close.frame.midY))
        sheetsTop.press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.98)))
        expect("[_]", in: app.staticTexts["result"])
        app.terminate()
    }

    func testCancelOnThePasswordDialogAnswersNone() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "reduce [request-password]")
        app.buttons["run"].tap()
        let typed = app.alerts.secureTextFields["password"]
        XCTAssertTrue(typed.waitForExistence(timeout: 15))
        typed.typeText("never sent")
        app.alerts.buttons["Cancel"].tap()
        expect("[_]", in: app.staticTexts["result"])
        app.terminate()
    }

    func testBrowsingAFileThatIsNotThereIsRefusedAndShowsNothing() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "e: try [browse %not-there.txt] e/id")
        app.buttons["run"].tap()
        expect("cannot-open", in: app.staticTexts["result"])
        XCTAssertFalse(app.navigationBars.firstMatch.exists, "a preview opened for a file that is not there")
        app.terminate()
    }

    func testBrowsingAFileShowsItInAPreview() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "write %shown.txt {shown by quick look} browse %shown.txt")
        app.buttons["run"].tap()
        let shown = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS 'shown by quick look' OR value CONTAINS 'shown by quick look'"))
            .firstMatch
        XCTAssertTrue(shown.waitForExistence(timeout: 15))
        app.terminate()
    }

    func testCancellingTheDocumentPickersAnswersNone() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "reduce [request-file request-dir]")
        app.buttons["run"].tap()
        for _ in 0..<2 {
            let cancel = app.buttons["Cancel"]
            XCTAssertTrue(cancel.waitForExistence(timeout: 15))
            cancel.tap()
        }
        expect("[_ _]", in: app.staticTexts["result"])
        app.terminate()
    }

    func testAFileSavedThroughThePickerIsWrittenWhereItWasPut() {
        let app = XCUIApplication()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        let name = "saved-\(UUID().uuidString.prefix(8)).txt"
        replaceSource(in: app, with: "f: request-file/save/file %\(name) write f {kept} read/string f")
        app.buttons["run"].tap()
        let move = app.buttons.matching(NSPredicate(format: "label IN {'Move', 'Save', 'Done'}")).firstMatch
        XCTAssertTrue(move.waitForExistence(timeout: 15))
        move.tap()
        expect(#""kept""#, in: app.staticTexts["result"])
        app.terminate()
    }

    func testTappingAScriptsNotificationIsHeardAsAClick() {
        let app = XCUIApplication()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let title = "Tap me \(UUID().uuidString.prefix(8))"
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            heard: copy [] n: open notification:// \
            n/awake: func [event] [append heard reduce [event/type event/data] true] \
            write n [title: {\(title)} body: {from the script} tag: {inbox}] \
            print {shown} wait [n 60] heard
            """)
        app.buttons["run"].tap()
        let allow = springboard.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        let banner = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", title)).firstMatch
        XCTAssertTrue(banner.waitForExistence(timeout: 30))
        banner.tap()
        expect(#"[active "inbox"]"#, in: app.staticTexts["result"])
        app.terminate()
    }

    func testAScriptReadsWhereTheDeviceIs() {
        let app = XCUIApplication()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(latitude: 52.5163, longitude: 13.3777))
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "here: read location://fine reduce [here/latitude here/longitude]")
        app.buttons["run"].tap()
        allowLocation(in: springboard)
        expect("[52.5163 13.3777]", in: app.staticTexts["result"])
        app.terminate()
    }

    func testAScriptWatchingTheDeviceHearsItMove() {
        let app = XCUIApplication()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(latitude: 52.5163, longitude: 13.3777))
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            seen: copy [] p: open location://fine \
            p/awake: func [event] [append seen p/data/latitude 48.8584 = p/data/latitude] \
            print {watching} wait [p 60] close p last seen
            """)
        app.buttons["run"].tap()
        allowLocation(in: springboard)
        expectContained("watching", in: app.staticTexts["output"])
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(latitude: 48.8584, longitude: 2.2945))
        expect("48.8584", in: app.staticTexts["result"])
        app.terminate()
    }

    private func allowLocation(in springboard: XCUIApplication) {
        let allow = springboard.buttons.matching(
            NSPredicate(format: "label IN {'Allow While Using App', 'Allow Once', 'Allow'}")).firstMatch
        if allow.waitForExistence(timeout: 5) { allow.tap() }
    }

    func testTurningTheDeviceWidensTheScriptsScreen() throws {
        let app = XCUIApplication()
        app.launch()
        XCUIDevice.shared.orientation = .portrait
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            load-gui view/no-wait make gob! [size: 300x200] was: none \
            forever [wait [gui-event-port 0:00:00.1] \
            if system/view/screen-gob/size <> was [was: system/view/screen-gob/size print rejoin [{screen } was]]]
            """)
        app.buttons["run"].tap()
        let output = app.staticTexts["output"]
        expectContained("screen ", in: output)
        let upright = try XCTUnwrap(lastPair(after: "screen ", in: output.label), output.label)
        XCUIDevice.shared.orientation = .landscapeLeft
        let widened = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            self.lastPair(after: "screen ", in: output.label).map { $0.dx > upright.dx } ?? false
        }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [widened], timeout: 15), .completed, output.label)
        XCUIDevice.shared.orientation = .portrait
        app.terminate()
    }

    func testADragMovesTheGuiExamplesSlider() throws {
        let app = openExamples()
        try dragAndExpectChange(of: "slider", by: CGVector(dx: 60, dy: 0), in: app)
        app.terminate()
    }

    func testTappingTheExamplesSliderRaisesNoKeyboard() throws {
        let app = openExamples()
        let slider = try bringIntoView("slider-at ", in: app)
        surfaceOrigin(in: app).withOffset(slider).tap()
        let raised = XCTNSPredicateExpectation(predicate: NSPredicate(format: "count > 0"), object: app.keyboards)
        XCTAssertEqual(XCTWaiter.wait(for: [raised], timeout: 3), .timedOut, "a tap on a slider raised the keyboard")
        app.terminate()
    }

    func testLettersTypedReachTheExamplesFieldWhichTheKeyboardDoesNotCover() throws {
        let app = openExamples()
        let output = app.staticTexts["output"]
        let field = try bringIntoView("field-at ", in: app)
        let surfaceFrame = surface(in: app).frame
        let fieldOnScreen = CGPoint(x: surfaceFrame.minX + field.dx, y: surfaceFrame.minY + field.dy)
        let fieldsOwnColour = colour(at: fieldOnScreen, in: XCUIScreen.main.screenshot())
        surfaceOrigin(in: app).withOffset(field).tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 15), "focusing the field raised no keyboard")
        app.typeText("Ada")
        expectContained("\nfield Ada", in: output)
        let keyboardTop = app.keyboards.firstMatch.frame.minY
        let shot = XCUIScreen.main.screenshot()
        let shown = stride(from: surfaceFrame.minY, to: keyboardTop, by: 1).contains { y in
            isClose(colour(at: CGPoint(x: fieldOnScreen.x, y: y), in: shot), to: fieldsOwnColour)
        }
        XCTAssertTrue(shown, "the field's colour \(fieldsOwnColour) shows nowhere above the keyboard at \(keyboardTop)")
        app.terminate()
    }

    func testADragMovesTheGuiExamplesScroller() throws {
        let app = openExamples()
        try dragAndExpectChange(of: "scroller", by: CGVector(dx: 40, dy: 40), in: app)
        app.terminate()
    }

    func testOnItsSideTheExamplesLayThemselvesOutAgainAndTheSliderStillDrags() throws {
        XCUIDevice.shared.orientation = .landscapeLeft
        defer { XCUIDevice.shared.orientation = .portrait }
        let app = openExamples()
        try dragAndExpectChange(of: "slider", by: CGVector(dx: 60, dy: 0), in: app)
        app.terminate()
    }

    private func openExamples() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["--example", "r3-gui"]
        app.launch()
        expectContained("\nopen", in: app.staticTexts["output"], timeout: 60)
        return app
    }

    private func dragAndExpectChange(of face: String, by distance: CGVector, in app: XCUIApplication) throws {
        let output = app.staticTexts["output"]
        let place = try bringIntoView("\(face)-at ", in: app)
        let was = try XCTUnwrap(lastLine(startingWith: "\(face) ", in: output.label), output.label)
        let origin = surfaceOrigin(in: app)
        origin.withOffset(place).press(forDuration: 0.1, thenDragTo: origin.withOffset(
            CGVector(dx: place.dx + distance.dx, dy: place.dy + distance.dy)))
        let moved = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            self.lastLine(startingWith: "\(face) ", in: output.label).map { $0 != was } ?? false
        }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [moved], timeout: 15), .completed, output.label)
    }

    private func bringIntoView(_ place: String, in app: XCUIApplication) throws -> CGVector {
        let output = app.staticTexts["output"]
        let clearOfTheEdge: CGFloat = 48
        for _ in 0...6 {
            let at = try XCTUnwrap(lastPair(after: place, in: output.label), output.label)
            let frame = surface(in: app).frame
            let high = frame.height
            if at.dy >= clearOfTheEdge && at.dy <= high - clearOfTheEdge { return at }
            let from = high / 2
            let by = max(-from + clearOfTheEdge, min(from - clearOfTheEdge, high / 2 - at.dy))
            let lifts = output.label.components(separatedBy: "\nlifted").count
            let origin = surfaceOrigin(in: app)
            let margin = try XCTUnwrap(lastPair(after: "margin-at ", in: output.label), output.label)
            origin.withOffset(CGVector(dx: margin.dx, dy: from)).press(
                forDuration: 0.1, thenDragTo: origin.withOffset(CGVector(dx: margin.dx, dy: from + by)))
            let lifted = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
                output.label.components(separatedBy: "\nlifted").count > lifts
            }, object: nil)
            XCTAssertEqual(XCTWaiter.wait(for: [lifted], timeout: 15), .completed, output.label)
        }
        throw NeverCameIntoView(place: place, printed: output.label)
    }

    private struct NeverCameIntoView: Error, CustomStringConvertible {
        let place: String
        let printed: String
        var description: String { "\(place)never came into view; printed: \(printed)" }
    }

    private func colour(at point: CGPoint, in shot: XCUIScreenshot) -> [Int] {
        let image = shot.image
        guard let cgImage = image.cgImage else { return [] }
        var pixel = [UInt8](repeating: 0, count: 4)
        let drawn = pixel.withUnsafeMutableBytes { bytes -> Bool in
            guard let context = CGContext(data: bytes.baseAddress, width: 1, height: 1, bitsPerComponent: 8,
                                          bytesPerRow: 4, space: CGColorSpaceCreateDeviceRGB(),
                                          bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            let across = (point.x * image.scale).rounded(.down)
            let down = (point.y * image.scale).rounded(.down)
            context.draw(cgImage, in: CGRect(x: -across, y: down - CGFloat(cgImage.height) + 1,
                                             width: CGFloat(cgImage.width), height: CGFloat(cgImage.height)))
            return true
        }
        return drawn ? pixel.prefix(3).map(Int.init) : []
    }

    private func isClose(_ one: [Int], to other: [Int]) -> Bool {
        one.count == 3 && other.count == 3 && zip(one, other).allSatisfy { abs($0 - $1) <= 12 }
    }

    private func surfaceOrigin(in app: XCUIApplication) -> XCUICoordinate {
        surface(in: app).coordinate(withNormalizedOffset: .zero)
    }

    private func surface(in app: XCUIApplication) -> XCUIElement {
        app.descendants(matching: .any)["surface"]
    }

    private func lastLine(startingWith start: String, in text: String) -> String? {
        text.split(separator: "\n").last { $0.hasPrefix(start) }.map(String.init)
    }

    private func lastPair(after start: String, in text: String) -> CGVector? {
        guard let line = lastLine(startingWith: start, in: text) else { return nil }
        let numbers = line.dropFirst(start.count).split(separator: "x").compactMap { Double($0) }
        return numbers.count == 2 ? CGVector(dx: numbers[0], dy: numbers[1]) : nil
    }

    private func swipe(in app: XCUIApplication, from start: CGFloat, to end: CGFloat) {
        app.coordinate(withNormalizedOffset: CGVector(dx: start, dy: 0.75))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: end, dy: 0.75)))
    }

    private func expectContained(_ text: String, in element: XCUIElement, timeout: TimeInterval = 15) {
        let matches = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label CONTAINS %@", text),
                                                object: element)
        XCTAssertEqual(XCTWaiter.wait(for: [matches], timeout: timeout), .completed,
                       "expected \(text) in \(element.label)")
    }

    private func redShare(of image: UIImage) throws -> Double {
        let picture = try XCTUnwrap(image.cgImage)
        let wide = picture.width
        let high = picture.height
        var rgba = [UInt8](repeating: 0, count: wide * high * 4)
        let context = try XCTUnwrap(CGContext(data: &rgba, width: wide, height: high, bitsPerComponent: 8,
                                              bytesPerRow: wide * 4, space: CGColorSpaceCreateDeviceRGB(),
                                              bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.draw(picture, in: CGRect(x: 0, y: 0, width: wide, height: high))
        var red = 0
        for at in stride(from: 0, to: rgba.count, by: 4) where rgba[at] > 200 && rgba[at + 1] < 60 && rgba[at + 2] < 60 {
            red += 1
        }
        return Double(red) / Double(wide * high)
    }

    private func replaceSource(in app: XCUIApplication, with source: String) {
        let field = app.textFields["source"]
        app.buttons["clearSource"].tap()
        field.tap()
        field.typeText(source + "\n")
    }

    private func expect(_ text: String, in element: XCUIElement) {
        let matches = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label == %@", text), object: element)
        XCTAssertEqual(XCTWaiter.wait(for: [matches], timeout: 15), .completed)
    }
}
