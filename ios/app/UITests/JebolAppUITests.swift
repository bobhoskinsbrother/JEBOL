import CoreLocation
import Network
import XCTest

final class JebolAppUITests: XCTestCase {
    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    override func tearDown() {
        if (testRun?.totalFailureCount ?? 0) > 0 {
            let app = XCUIApplication()
            let status = app.staticTexts["status"]
            let result = app.staticTexts["result"]
            print("after failing: status \(status.exists ? status.label : "none"), result \(result.exists ? result.label : "none")")
            print("after failing: \(app.debugDescription)")
        }
        super.tearDown()
    }
    func testDisplaysNativeOnePlusTwoAndEvaluatesEditedSource() {
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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

    func testOpeningAnAlarmsNotificationFromNotificationCentreRunsTheAlarmsScript() {
        let app = freshApp()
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
        openThroughView(notificationInCentre(titled: "ring", in: springboard),
                        titled: "JEBOL", in: springboard)
        expectContained(#""rang""#, in: app.staticTexts["result"])
        app.terminate()
    }

    func testAPasswordIsTypedIntoTheHostsOwnHiddenField() {
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "e: try [browse %not-there.txt] e/id")
        app.buttons["run"].tap()
        expect("cannot-open", in: app.staticTexts["result"])
        XCTAssertFalse(app.navigationBars.firstMatch.exists, "a preview opened for a file that is not there")
        app.terminate()
    }

    func testBrowsingAFileShowsItInAPreview() {
        let app = freshApp()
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
        let app = freshApp()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "reduce [request-file request-dir]")
        app.buttons["run"].tap()
        for _ in 0..<2 {
            let cancel = app.buttons["Cancel"]
            let back = app.buttons["DOC.navBarButton.backInHistory"]
            XCTAssertTrue(cancel.waitForExistence(timeout: 15) || back.exists, "the picker has neither Cancel nor Back")
            if !cancel.exists {
                back.tap()
                XCTAssertTrue(cancel.waitForExistence(timeout: 15), "the picker's top folder has no Cancel")
            }
            cancel.tap()
        }
        expect("[_ _]", in: app.staticTexts["result"])
        app.terminate()
    }

    func testAFileSavedThroughThePickerIsWrittenWhereItWasPut() {
        let app = freshApp()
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

    func testAFilePickedIsReadAndWrittenAtItsPathAndStillReadsThereAfterTheAppIsEndedAndLaunchedAgain() throws {
        let name = "picked-\(UUID().uuidString.prefix(8)).txt"
        let app = runningScript("f: request-file/save/file %\(name) write f {first} print {saved}")
        let move = app.buttons.matching(NSPredicate(format: "label IN {'Move', 'Save', 'Done'}")).firstMatch
        XCTAssertTrue(move.waitForExistence(timeout: 15))
        move.tap()
        let output = app.staticTexts["output"]
        expectContained("saved", in: output)
        replaceSource(in: app, with: """
            f: request-file print rejoin [{picked } mold f { } read/string f] write f {changed} print {written}
            """)
        app.buttons["run"].tap()
        let pick = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@",
            String(name.dropLast(4)))).firstMatch
        XCTAssertTrue(pick.waitForExistence(timeout: 15), "the file saved is not in the picker")
        pick.tap()
        expectContained("written", in: output)
        let picked = try XCTUnwrap(output.label.components(separatedBy: "\n")
            .first { $0.hasPrefix("picked ") }, output.label)
        XCTAssertTrue(picked.hasSuffix(" first"), picked)
        let path = String(picked.dropFirst("picked ".count).dropLast(" first".count))
        XCTAssertTrue(path.hasPrefix("%/picked/"), path)
        app.terminate()
        let again = runningScript("print rejoin [{again } read/string \(path)]")
        expectContained("again changed", in: again.staticTexts["output"])
        again.terminate()
    }

    func testAFolderPickedIsListedAndAFileTheScriptMakesInItIsThereWhenItIsPickedAgain() {
        let name = "made-\(UUID().uuidString.prefix(8)).txt"
        let app = runningScript("""
            d: request-dir write d/\(name) {made here} \
            print rejoin [{listed } either find read d %\(name) [{yes}] [{no}]] \
            print rejoin [{read } read/string d/\(name)]
            """)
        tapFolderPickersOpen(in: app)
        let output = app.staticTexts["output"]
        expectContained("listed yes", in: output)
        expectContained("read made here", in: output)
        replaceSource(in: app, with: """
            d: request-dir print rejoin [{again } either find read d %\(name) [{yes}] [{no}]]
            """)
        app.buttons["run"].tap()
        tapFolderPickersOpen(in: app)
        expectContained("again yes", in: output)
        app.terminate()
    }

    func testTappingAScriptsNotificationIsHeardAsAClick() {
        let app = freshApp()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let title = "Tap me \(UUID().uuidString.prefix(8))"
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: """
            heard: copy [] n: open notification:// \
            n/awake: func [event] [append heard reduce [to word! event/type event/data] true] \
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

    func testANotificationClearedFromNotificationCentreIsHeardAsClose() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let title = "Clear me \(UUID().uuidString.prefix(8))"
        let app = runningScript("""
            heard: copy [] n: open notification:// \
            n/awake: func [event] [append heard reduce [to word! event/type event/data] true] \
            write n [title: {\(title)} body: {from the script} tag: {inbox}] \
            print {shown} wait [n 120] heard
            """)
        let allow = springboard.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        expectContained("shown", in: app.staticTexts["output"])
        let entry = notificationInCentre(titled: title, in: springboard)
        entry.swipeLeft()
        let row = entry.frame
        let clear = springboard.buttons.matching(NSPredicate { button, _ in
            guard let button = button as? XCUIElementAttributes else { return false }
            return ["Clear", "Clear All"].contains(button.label) && button.frame.midY > row.minY
                && button.frame.midY < row.maxY
        }).firstMatch
        if !clear.waitForExistence(timeout: 10) {
            failShowing(springboard, "no Clear beside the notification")
        }
        clear.tap()
        let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: entry)
        if XCTWaiter.wait(for: [gone], timeout: 10) != .completed {
            failShowing(springboard, "the notification stayed after Clear")
        }
        app.activate()
        expect(#"[close "inbox"]"#, in: app.staticTexts["result"])
        app.terminate()
    }

    func testATapOnTheNotificationOfAnAppThatHasEndedStartsItAndItsScriptHearsTheTap() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let title = "Later \(UUID().uuidString.prefix(8))"
        let firstRun = "first-run-\(UUID().uuidString.prefix(8))"
        let app = runningScript("""
            n: open notification:// heard: none n/awake: func [event] [heard: event true] \
            if not exists? %\(firstRun) [write %\(firstRun) {} write n [title: {\(title)} tag: {later}] \
            print {shown, quitting} quit] \
            wait [n 90] print rejoin [{heard } heard/type { } heard/data]
            """)
        let allow = springboard.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        expectContained("shown, quitting", in: app.staticTexts["output"])
        XCUIDevice.shared.press(.home)
        app.terminate()
        openThroughView(notificationInCentre(titled: title, in: springboard),
                        titled: title, in: springboard)
        if !app.wait(for: .runningForeground, timeout: 30) {
            failShowing(springboard, "the tap did not start the app")
        }
        expectContained("heard active later", in: app.staticTexts["output"], timeout: 60)
        app.terminate()
    }

    private func openNotificationCentre(in springboard: XCUIApplication) -> XCUIElement {
        let centre = springboard.otherElements["combined-list-view"]
        let centreIsOpen = NSPredicate { _, _ in centre.exists && centre.frame.minY == 0 }
        let passingBanner = springboard.descendants(matching: .any)
            .matching(identifier: "NotificationShortLookView").firstMatch
        for _ in 1...3 {
            let top = springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.0))
            let bottom = springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.75))
            top.press(forDuration: 0.1, thenDragTo: bottom)
            let opened = XCTNSPredicateExpectation(predicate: centreIsOpen, object: nil)
            if XCTWaiter.wait(for: [opened], timeout: 3) == .completed { return centre }
            let passed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"),
                                                   object: passingBanner)
            _ = XCTWaiter.wait(for: [passed], timeout: 30)
        }
        failShowing(springboard, "Notification Centre did not open")
        return centre
    }

    private func notificationInCentre(titled title: String, in springboard: XCUIApplication) -> XCUIElement {
        let centre = openNotificationCentre(in: springboard)
        let entry = centre.descendants(matching: .any).matching(identifier: "NotificationShortLookView")
            .matching(NSPredicate(format: "label CONTAINS %@", title)).firstMatch
        if entry.waitForExistence(timeout: 5) && entry.isHittable {
            return entry
        }
        let group = centre.descendants(matching: .any).matching(identifier: "ListCell")
            .matching(NSPredicate(format: "label CONTAINS %@", title)).firstMatch
        if !group.waitForExistence(timeout: 30) {
            failShowing(springboard, "the notification is not in Notification Centre")
        }
        group.tap()
        let opened = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == true AND hittable == true"),
                                               object: entry)
        if XCTWaiter.wait(for: [opened], timeout: 10) != .completed {
            failShowing(springboard, "the notification's group did not open")
        }
        return entry
    }

    private func openThroughView(_ entry: XCUIElement, titled title: String, in springboard: XCUIApplication) {
        entry.swipeLeft()
        let view = springboard.buttons.matching(NSPredicate(format: "label == 'View'")).firstMatch
        if !view.waitForExistence(timeout: 10) {
            failShowing(springboard, "no View beside the notification")
        }
        view.tap()
        let expanded = springboard.buttons.matching(identifier: "NotificationTitle")
            .matching(NSPredicate(format: "label == %@", title)).firstMatch
        if !expanded.waitForExistence(timeout: 10) {
            failShowing(springboard, "View did not show the notification")
        }
        expanded.tap()
    }

    private func failShowing(_ screen: XCUIApplication, _ why: String) {
        print("after failing: on screen \(screen.debugDescription)")
        XCTFail(why)
    }

    func testAScriptReadsWhereTheDeviceIs() {
        let app = freshApp()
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
        let app = freshApp()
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
        let app = freshApp()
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

    private static let aFieldThatSaysWhatIsSelected = """
        w: view/no-wait [words: field 300x24 {hello world}] \
        walk: func [gob] [foreach sub any [gob/pane []] [\
        if all [object? sub/data 'words = select sub/data 'name] [words: sub/data] walk sub]] \
        walk w \
        shown: first words/gob/pane \
        world-at: second map-gob-offset/reverse shown \
        1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit 9 \
        selected: does [any [all [words/state/mark-head \
        copy/part words/state/mark-head words/state/mark-tail] {nothing}]] \
        caret: does [either words/state/cursor [index? words/state/cursor] [0]] \
        loop 4 [wait [gui-event-port 0]] \
        print rejoin [{world-at } w/offset + world-at] \
        was: none \
        forever [wait [gui-event-port 0:00:00.1] \
        now-selected: rejoin [selected { at } caret] \
        if now-selected <> was [was: now-selected print rejoin [{selected } now-selected]]]
        """

    func testADoubleTapOnAFieldsWordSelectsTheWord() throws {
        let app = runningScript(Self.aFieldThatSaysWhatIsSelected)
        let output = app.staticTexts["output"]
        expectContained("world-at ", in: output)
        let world = try XCTUnwrap(lastPair(after: "world-at ", in: output.label), output.label)
        surfaceOrigin(in: app).withOffset(world).doubleTap()
        expectContained("\nselected world at ", in: output)
        app.terminate()
    }

    func testASingleTapOnAFieldsWordPlacesTheCaretThereAndSelectsNothing() throws {
        let app = runningScript(Self.aFieldThatSaysWhatIsSelected)
        let output = app.staticTexts["output"]
        expectContained("world-at ", in: output)
        let world = try XCTUnwrap(lastPair(after: "world-at ", in: output.label), output.label)
        surfaceOrigin(in: app).withOffset(world).tap()
        expectContained("\nselected nothing at 9", in: output)
        XCTAssertFalse(output.label.contains("selected world"), output.label)
        app.terminate()
    }

    func testALongPressOnAFieldsWordSelectsItAndTheMenusCopyPutsItOnTheClipboard() throws {
        let app = runningScript("""
            write clipboard:// {} \
            w: view/no-wait [words: field 300x24 {hello world} box 300x150] \
            walk: func [gob] [foreach sub any [gob/pane []] [\
            if all [object? sub/data 'words = select sub/data 'name] [words: sub/data] walk sub]] \
            walk w \
            shown: first words/gob/pane \
            world-at: second map-gob-offset/reverse shown \
            1x8 + caret-to-offset shown back tail shown/text at words/facets/text-edit 9 \
            loop 4 [wait [gui-event-port 0]] \
            print rejoin [{world-at } w/offset + world-at] \
            menu-shown: false copied: {} \
            forever [wait [gui-event-port 0:00:00.1] \
            if all [not menu-shown block? touch-selection/menu-places not empty? touch-selection/menu-places] [\
            menu-shown: true print rejoin [{copy-at } touch-menu-place 'copy]] \
            held: attempt [read clipboard://] \
            if all [string? held held <> copied] [copied: held print rejoin [{clipboard } held]]]
            """)
        let output = app.staticTexts["output"]
        expectContained("world-at ", in: output)
        let world = try XCTUnwrap(lastPair(after: "world-at ", in: output.label), output.label)
        surfaceOrigin(in: app).withOffset(world).press(forDuration: 1.0)
        expectContained("\ncopy-at ", in: output)
        let copy = try XCTUnwrap(lastPair(after: "copy-at ", in: output.label), output.label)
        surfaceOrigin(in: app).withOffset(copy).tap()
        expectContained("\nclipboard world", in: output)
        app.terminate()
    }

    func testTwoFingersMovingUpTogetherScrollAWindowTallerThanTheScreen() throws {
        let app = runningScript("""
            w: view/no-wait [box 300x700 box 300x700 box 300x700] \
            loop 4 [wait [gui-event-port 0]] \
            was: w/1/offset/y \
            print rejoin [{middle-at } w/offset + (w/size / 2)] \
            until [wait [gui-event-port 0:00:00.1] w/1/offset/y <> was] \
            print rejoin [{scrolled-by } was - w/1/offset/y]
            """)
        let output = app.staticTexts["output"]
        expectContained("middle-at ", in: output)
        let middle = try XCTUnwrap(lastPair(after: "middle-at ", in: output.label), output.label)
        let high = surface(in: app).frame.height
        let start = min(middle.dy + 100, high - 40)
        try moveTwoFingers(in: app,
                           from: [CGVector(dx: middle.dx - 50, dy: start), CGVector(dx: middle.dx + 50, dy: start)],
                           to: [CGVector(dx: middle.dx - 50, dy: start - 200), CGVector(dx: middle.dx + 50, dy: start - 200)])
        expectContained("\nscrolled-by ", in: output)
        XCTAssertFalse(output.label.contains("scrolled-by -"), output.label)
        app.terminate()
    }

    func testTwoFingersDrawnApartOnAFaceThatTakesOnZoomZoomItByTheChangeInTheirDistance() throws {
        let app = runningScript("""
            load-gui \
            stylize [zoomer: box [actors: [on-zoom: [set 'zoomed zoomed * arg/data set 'how arg/flags]]]] \
            zoomed: 1.0 how: none \
            w: view/no-wait [z: zoomer 300x300] \
            loop 4 [wait [gui-event-port 0]] \
            print rejoin [{middle-at } w/offset + (w/size / 2)] \
            until [wait [gui-event-port 0:00:00.1] zoomed >= 2.0] \
            print rejoin [{zoomed-past-twice } mold how]
            """)
        let output = app.staticTexts["output"]
        expectContained("middle-at ", in: output)
        let middle = try XCTUnwrap(lastPair(after: "middle-at ", in: output.label), output.label)
        try moveTwoFingers(in: app,
                           from: [CGVector(dx: middle.dx - 40, dy: middle.dy), CGVector(dx: middle.dx + 40, dy: middle.dy)],
                           to: [CGVector(dx: middle.dx - 140, dy: middle.dy), CGVector(dx: middle.dx + 140, dy: middle.dy)])
        expectContained("\nzoomed-past-twice [touch]", in: output)
        app.terminate()
    }

    func testATapOnAWindowReachesItsHandlerAtItsPlaceInTheWindow() {
        let app = runningScript("""
            window: view/no-wait make gob! [size: 300x200 color: 200.40.40] window/offset: 10x150 \
            show system/view/screen-gob \
            handle-events [name: 'taps priority: 100 handler: func [event] [\
            if event/type = 'up [print rejoin [{up-at } event/offset]] none]] \
            print {ready} do-events
            """)
        let output = app.staticTexts["output"]
        expectContained("ready", in: output)
        surfaceOrigin(in: app).withOffset(CGVector(dx: 110, dy: 200)).tap()
        expectContained("up-at 100x50", in: output)
        app.terminate()
    }

    func testAWindowPlacedPastTheScreensRightEdgeIsShownAgainstItAndATapCountsFromWhereItIsShown() throws {
        let app = runningScript("""
            window: view/no-wait make gob! [size: 300x200 color: 40.200.200] window/offset: 5000x150 \
            show system/view/screen-gob \
            handle-events [name: 'taps priority: 100 handler: func [event] [\
            if event/type = 'up [print rejoin [{up-at } event/offset]] none]] \
            print rejoin [{ready } to integer! system/view/screen-gob/size/x] do-events
            """)
        let output = app.staticTexts["output"]
        expectContained("ready ", in: output)
        let wide = try XCTUnwrap(lastLine(startingWith: "ready ", in: output.label).flatMap { Double($0.dropFirst(6)) },
                                 output.label)
        surfaceOrigin(in: app).withOffset(CGVector(dx: wide - 50, dy: 200)).tap()
        expectContained("up-at 250x50", in: output)
        app.terminate()
    }

    func testQuitEndsTheScriptTheAppStaysInFrontAndNothingIsAnError() {
        let app = runningScript("""
            window: view/no-wait make gob! [size: 300x200 color: 40.200.40] window/offset: 10x150 \
            show system/view/screen-gob \
            tapped: false \
            handle-events [name: 'taps priority: 100 handler: func [event] [\
            if event/type = 'up [tapped: true] none]] \
            print {ready} \
            until [wait [system/ports/event 0:00:00.1] tapped] \
            quit
            """)
        expectContained("ready", in: app.staticTexts["output"])
        surfaceOrigin(in: app).withOffset(CGVector(dx: 110, dy: 200)).tap()
        expect("QUIT_EARLY", in: app.staticTexts["status"])
        XCTAssertEqual(app.state, .runningForeground)
        app.terminate()
    }

    func testAScriptThatRunsToItsEndLeavesItsWindowShowing() throws {
        let app = runningScript("""
            view/no-wait make gob! [size: 300x200 color: 40.40.200] \
            print {ended}
            """)
        expectContained("ended", in: app.staticTexts["output"])
        expect("PRODUCED_VALUE", in: app.staticTexts["status"])
        XCTAssertEqual(app.state, .runningForeground)
        XCTAssertGreaterThan(try blueShare(of: surface(in: app).screenshot().image), 0.05)
        app.terminate()
    }

    func testARestartInPlaceLeavesNoWindowPlaceOrKeyboardBehind() throws {
        let app = runningScript("""
            view/no-wait make gob! [size: 300x200 color: 255.0.0] \
            go 'second unsaved-work true \
            show-soft-keyboard \
            print rejoin [{at } mold current-place] do-events
            """)
        let output = app.staticTexts["output"]
        expectContained("at [second]", in: output)
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 15), "the first script raised no keyboard")
        expectRedShare(in: app, toBe: { $0 > 0.05 }, "the first script's window is on the surface")
        replaceSource(in: app, with: """
            print rejoin [{windows } length? any [system/view/screen-gob/pane []]] \
            print rejoin [{place } mold current-place] print {ready} do-events
            """)
        app.buttons["run"].tap()
        expectContained("windows 0", in: output)
        expectContained("place []", in: output)
        expectContained("ready", in: output)
        let lowered = XCTNSPredicateExpectation(predicate: NSPredicate(format: "count == 0"), object: app.keyboards)
        XCTAssertEqual(XCTWaiter.wait(for: [lowered], timeout: 15), .completed, "the keyboard stayed up")
        expectRedShare(in: app, toBe: { $0 < 0.01 }, "the last script's window is gone from the surface")
        XCTAssertFalse(output.label.contains("at [second]"), output.label)
        app.terminate()
    }

    func testARestartThatComesWhileTheLastScriptIsStillStartingEndsItAllTheSame() {
        let app = freshApp()
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "print {first} do-events")
        app.buttons["run"].tap()
        app.buttons["run"].tap()
        replaceSource(in: app, with: "print {second} do-events")
        app.buttons["run"].tap()
        let output = app.staticTexts["output"]
        expectContained("second", in: output)
        XCTAssertFalse(output.label.contains("first"), output.label)
        XCTAssertFalse(app.staticTexts["status"].label.lowercased().contains("error"), app.staticTexts["status"].label)
        app.terminate()
    }

    func testWhatAScriptSavesIsThereAfterTheAppIsEndedAndLaunchedAgain() {
        let kept = "kept \(UUID().uuidString.prefix(8))"
        let app = runningScript("write %kept.txt {\(kept)} print {saved}")
        expectContained("saved", in: app.staticTexts["output"])
        app.terminate()
        let again = runningScript("print rejoin [{read } read/string %kept.txt]")
        expectContained("read \(kept)", in: again.staticTexts["output"])
        again.terminate()
    }

    func testBrowseOfAUrlOpensItInSafari() {
        let app = runningScript("browse http://127.0.0.1:9/jebol print {browsed}")
        let safari = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
        XCTAssertTrue(safari.wait(for: .runningForeground, timeout: 30), "Safari did not come to the front")
        safari.terminate()
        app.terminate()
    }

    func testTheUserSayingNoToLocationIsCannotOpen() {
        let app = freshApp()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        app.resetAuthorizationStatus(for: .location)
        defer { app.resetAuthorizationStatus(for: .location) }
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "error: try [read location://fine] error/id")
        app.buttons["run"].tap()
        let refuse = springboard.buttons["Don’t Allow"]
        XCTAssertTrue(refuse.waitForExistence(timeout: 15), "no location question was asked")
        refuse.tap()
        expect("cannot-open", in: app.staticTexts["result"])
        app.terminate()
    }

    func testLocationSwitchedOffIsNoServiceAndNothingIsAsked() {
        let app = freshApp()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        app.resetAuthorizationStatus(for: .location)
        addTeardownBlock { self.turnSwitch("Location Services", on: true, under: ["Privacy & Security", "Location Services"]) }
        turnSwitch("Location Services", on: false, under: ["Privacy & Security", "Location Services"])
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "error: try [read location://fine] error/id")
        app.buttons["run"].tap()
        expect("no-service", in: app.staticTexts["result"])
        XCTAssertFalse(springboard.buttons["Don’t Allow"].exists, "the user was asked for a location that is off")
        app.terminate()
    }

    func testNotificationsTheUserRefusedInSettingsAreCannotOpen() {
        let app = freshApp()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "write notification:// [title: {Backup}] {shown}")
        app.buttons["run"].tap()
        let allow = springboard.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        expect(#""shown""#, in: app.staticTexts["result"])
        app.terminate()

        addTeardownBlock { self.turnSwitch("Allow Notifications", on: true, under: ["Apps", "JEBOL", "Notifications"]) }
        turnSwitch("Allow Notifications", on: false, under: ["Apps", "JEBOL", "Notifications"])
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: "error: try [write notification:// [title: {Backup}]] reduce [error/id error/arg2]")
        app.buttons["run"].tap()
        expect(#"[cannot-open "the user refused"]"#, in: app.staticTexts["result"])
        app.terminate()
    }

    private func turnSwitch(_ name: String, on wanted: Bool, under pages: [String]) {
        let settings = XCUIApplication(bundleIdentifier: "com.apple.Preferences")
        settings.terminate()
        settings.launch()
        for page in pages { openPage(page, in: settings) }
        let control = settings.switches[name].firstMatch
        if !control.waitForExistence(timeout: 15) { failShowing(settings, "Settings has no switch \(name)") }
        let value = wanted ? "1" : "0"
        if control.value as? String != value {
            control.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5)).tap()
            let confirm = settings.buttons["Turn Off"]
            if !wanted && confirm.waitForExistence(timeout: 5) { confirm.tap() }
        }
        let turned = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", value), object: control)
        if XCTWaiter.wait(for: [turned], timeout: 15) != .completed {
            failShowing(settings, "\(name) did not turn \(wanted ? "on" : "off")")
        }
        settings.terminate()
    }

    private func openPage(_ name: String, in settings: XCUIApplication) {
        let row = settings.staticTexts[name].firstMatch
        _ = row.waitForExistence(timeout: 5)
        var swipesLeft = 8
        while !(row.exists && row.isHittable) && swipesLeft > 0 {
            settings.swipeUp()
            swipesLeft -= 1
        }
        if !(row.exists && row.isHittable) { failShowing(settings, "Settings has no page \(name)") }
        row.tap()
    }

    func testAnAppIOSEndedComesBackAtThePlaceItWasOn() {
        let app = runningScript("""
            view/no-wait make gob! [size: 300x200 color: 40.160.40] \
            print rejoin [{started-at } mold current-place] \
            if empty? current-place [go 'second] \
            print {ready} do-events
            """)
        expectContained("ready", in: app.staticTexts["output"])
        XCUIDevice.shared.press(.home)
        XCTAssertTrue(app.wait(for: .runningBackground, timeout: 15), "the app did not go to the background")
        app.terminate()
        app.launchArguments = []
        app.launch()
        expectContained("started-at [second]", in: app.staticTexts["output"], timeout: 60)
        app.terminate()
    }

    private func expectRedShare(in app: XCUIApplication, toBe wanted: @escaping (Double) -> Bool, _ meaning: String) {
        var last = -1.0
        let shown = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            last = (try? self.redShare(of: self.surface(in: app).screenshot().image)) ?? -1
            return wanted(last)
        }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [shown], timeout: 15), .completed, "\(meaning): red share \(last)")
    }

    func testAScriptReachesAServerOnTheHostOverTcpHttpAndTlsWithARootTheTestSupplies() throws {
        let folder = try XCTUnwrap(ProcessInfo.processInfo.environment["JEBOL_HOST_TLS"],
                                   "the test runner was given no host TLS folder")
        let plain = try HostServer(tls: nil)
        let secure = try HostServer(tls: try HostServer.identity(
            from: URL(fileURLWithPath: folder).appendingPathComponent("localhost.p12")))
        defer {
            plain.stop()
            secure.stop()
        }
        let root = try String(contentsOf: URL(fileURLWithPath: folder).appendingPathComponent("test-root.pem"),
                              encoding: .ascii)
        let app = runningScript("""
            said: func [text] [either find text {from the host} ["reached"] [text]] \
            reply: copy #{} \
            port: open tcp://127.0.0.1:\(plain.port) \
            port/awake: func [event] [switch event/type [\
            lookup [open event/port] \
            connect [write event/port {GET / HTTP/1.0^M^J^M^J}] \
            wrote [read event/port] \
            read [append reply event/port/data clear event/port/data read event/port] \
            close [return true]] false] \
            wait [port 30] close port \
            print rejoin ["tcp " said to string! reply] \
            print rejoin ["http " said either error? e: try [read/string http://127.0.0.1:\(plain.port)/] [form e/id] [e]] \
            print rejoin ["tls " said either error? e: try [read/string https://127.0.0.1:\(secure.port)/] [form e/id] [e]]
            """, trusting: root)
        let output = app.staticTexts["output"]
        expectContained("tcp reached", in: output, timeout: 60)
        expectContained("http reached", in: output, timeout: 60)
        expectContained("tls reached", in: output, timeout: 60)
        app.terminate()
    }

    private func freshApp() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments += ["-ApplePersistenceIgnoreState", "YES"]
        return app
    }

    private func tapFolderPickersOpen(in app: XCUIApplication) {
        let testsFolder = app.cells.matching(NSPredicate(format: "identifier BEGINSWITH 'jebol-tests'")).firstMatch
        if testsFolder.waitForExistence(timeout: 5) {
            testsFolder.tap()
            let entered = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: testsFolder)
            XCTAssertEqual(XCTWaiter.wait(for: [entered], timeout: 15), .completed, "the folder picker did not open jebol-tests")
        }
        let open = app.buttons["DOCPicker.actionButton"]
        let enabled = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == true AND enabled == true"),
                                                object: open)
        XCTAssertEqual(XCTWaiter.wait(for: [enabled], timeout: 15), .completed, "the folder picker's Open is not there to tap")
        open.tap()
        let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: open)
        XCTAssertEqual(XCTWaiter.wait(for: [gone], timeout: 15), .completed, "the folder picker stayed open after Open")
    }

    private func runningScript(_ source: String, trusting root: String? = nil) -> XCUIApplication {
        let app = freshApp()
        if let root { app.launchEnvironment["JEBOL_TRUST"] = root }
        app.launch()
        expect("3", in: app.staticTexts["result"])
        replaceSource(in: app, with: source)
        app.buttons["run"].tap()
        return app
    }

    private func moveTwoFingers(in app: XCUIApplication, from starts: [CGVector], to ends: [CGVector]) throws {
        let frame = surface(in: app).frame
        let onScreen = { (at: CGVector) in CGPoint(x: frame.minX + at.dx, y: frame.minY + at.dy) }
        let record = try TwoFingerGesture(name: "two fingers")
        for (start, end) in zip(starts, ends) {
            try record.addFinger(from: onScreen(start), to: onScreen(end), seconds: 0.6)
        }
        try record.perform()
    }

    private func blueShare(of image: UIImage) throws -> Double {
        let picture = try XCTUnwrap(image.cgImage)
        let wide = picture.width
        let high = picture.height
        var rgba = [UInt8](repeating: 0, count: wide * high * 4)
        let context = try XCTUnwrap(CGContext(data: &rgba, width: wide, height: high, bitsPerComponent: 8,
                                              bytesPerRow: wide * 4, space: CGColorSpaceCreateDeviceRGB(),
                                              bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.draw(picture, in: CGRect(x: 0, y: 0, width: wide, height: high))
        var blue = 0
        for at in stride(from: 0, to: rgba.count, by: 4) where rgba[at + 2] > 170 && rgba[at] < 80 && rgba[at + 1] < 80 {
            blue += 1
        }
        return Double(blue) / Double(wide * high)
    }

    private func openExamples() -> XCUIApplication {
        let app = freshApp()
        app.launchArguments += ["--example", "r3-gui"]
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
                       "expected \(text) in \(element.exists ? element.label : "no element")")
    }

    private static let examplesIdentity = "dev.jebol.example.notes"
    private static let homeScreenPages = 4

    func testTheExampleAppJebolDevtoolsPackagedIsInstalledUnderItsOwnIdentityVersionAndName() throws {
        let log = try ScriptLog()
        let described = try log.appInfo(Self.examplesIdentity)

        XCTAssertTrue(described.contains("CFBundleShortVersionString = \"1.0.0\""), described)
        XCTAssertTrue(described.contains("CFBundleVersion = 1"), described)
        XCTAssertTrue(described.contains("CFBundleDisplayName = Notes"), described)
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.press(.home)
        XCTAssertTrue(springboard.icons["Notes"].waitForExistence(timeout: 10), springboard.debugDescription)
    }

    func testTheExampleAppOpensFromItsIconRunsItsOwnScriptAndHearsATapOnItsButton() throws {
        let log = try ScriptLog()
        let app = XCUIApplication(bundleIdentifier: Self.examplesIdentity)
        app.terminate()
        let from = try log.count()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.press(.home)
        let icon = springboard.icons["Notes"]
        XCTAssertTrue(icon.waitForExistence(timeout: 10), springboard.debugDescription)
        for _ in 0..<Self.homeScreenPages where !icon.isHittable {
            springboard.swipeLeft()
        }
        if !icon.isHittable {
            failShowing(springboard, "the example app's icon is on none of the first \(Self.homeScreenPages) home screen pages")
        }
        icon.tap()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30))
        let button = try log.pair(of: Self.examplesIdentity, after: "button-at ", from: from)
        _ = try log.line(of: Self.examplesIdentity, starting: "open", from: from)
        let preview = try log.pair(of: Self.examplesIdentity, after: "preview-corner-at ", from: from)
        XCTAssertLessThanOrEqual(button.dx * 2, surface(in: app).frame.width + 2,
                                 "the example's button, from its left margin to its right, is on the screen")
        XCTAssertLessThanOrEqual(preview.dx, surface(in: app).frame.width,
                                 "the example's camera preview ends on the screen")

        surfaceOrigin(in: app).withOffset(button).tap()

        XCTAssertEqual(try log.line(of: Self.examplesIdentity, starting: "notes ", from: from).text, "notes 1")
        app.terminate()
    }

    func testTheExampleAppsReminderIsShownUnderThePermissionItsAppRebUsesAndATapOnItIsHeard() throws {
        let log = try ScriptLog()
        let app = XCUIApplication(bundleIdentifier: Self.examplesIdentity)
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        app.terminate()
        let from = try log.count()
        app.activate()
        let reminder = try log.pair(of: Self.examplesIdentity, after: "reminder-at ", from: from)
        _ = try log.line(of: Self.examplesIdentity, starting: "open", from: from)

        surfaceOrigin(in: app).withOffset(reminder).tap()
        let allow = springboard.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        let reminded = try log.line(of: Self.examplesIdentity, starting: "reminded", from: from)
        XCTAssertEqual(reminded.text, "reminded")
        let banner = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", "You have 0 notes")).firstMatch
        if !banner.waitForExistence(timeout: 30) {
            failShowing(springboard, "the example app's reminder was not shown")
        }
        banner.tap()

        XCTAssertEqual(try log.line(of: Self.examplesIdentity, starting: "heard ", from: reminded.index).text,
                       "heard active notes")
        app.terminate()
    }

    func testTheExampleAppRunsWhatADevServerServesShowsItsProblemsAndStartsAgainWithAnyDialogClosed() throws {
        let log = try ScriptLog()
        let server = try StandInDevServer()
        let app = XCUIApplication(bundleIdentifier: Self.examplesIdentity)
        app.launchEnvironment["JEBOL_DEV_SERVER"] = String(server.begin())
        defer { server.end() }
        server.give(start: "one-0", list: "a1 main.reb\n",
                    files: ["main.reb": "print {served one} request-password do-events"])
        let from = try log.count()

        app.launch()
        _ = try log.line(of: Self.examplesIdentity, starting: "served one", from: from)
        XCTAssertTrue(app.alerts["Password"].waitForExistence(timeout: 15), app.debugDescription)

        server.give(start: "one-1", list: "a2 main.reb\n", files: ["main.reb": "print {served two} do-events"])
        _ = try log.line(of: Self.examplesIdentity, starting: "served two", from: from)
        XCTAssertTrue(app.alerts["Password"].waitForNonExistence(timeout: 15), app.debugDescription)

        server.showProblem("main.reb does not load:\n** near: [")
        let problem = app.alerts["main.reb does not load:"]
        XCTAssertTrue(problem.waitForExistence(timeout: 15), app.debugDescription)
        XCTAssertTrue(problem.staticTexts["** near: ["].exists, app.debugDescription)

        server.give(start: "one-2", list: "a3 main.reb\n", files: ["main.reb": "print {served three} do-events"])
        _ = try log.line(of: Self.examplesIdentity, starting: "served three", from: from)
        XCTAssertTrue(problem.waitForNonExistence(timeout: 15), app.debugDescription)

        server.showProblem("main.reb does not load:\n** near: (")
        XCTAssertTrue(problem.staticTexts["** near: ("].waitForExistence(timeout: 15), app.debugDescription)
        problem.buttons["OK"].tap()
        XCTAssertTrue(problem.waitForNonExistence(timeout: 15), app.debugDescription)
        app.terminate()
    }

    func testTheExampleAppRunsWhatItCarriesWhenTheDevServerItWasOpenedForHasGone() throws {
        let log = try ScriptLog()
        let server = try StandInDevServer()
        let app = XCUIApplication(bundleIdentifier: Self.examplesIdentity)
        app.launchEnvironment["JEBOL_DEV_SERVER"] = String(server.begin())
        server.end()
        let from = try log.count()

        app.launch()

        _ = try log.line(of: Self.examplesIdentity, starting: "open", from: from)
        app.terminate()
    }

    func testSafariOpensTheShippedSiteAndASwipeFromTheScreensEdgeMovesTheSitesHistory() throws {
        let folder = try XCTUnwrap(ProcessInfo.processInfo.environment["JEBOL_HOST_SITE"],
                                   "the run gives no site to serve")
        let site = try HostServer(site: URL(fileURLWithPath: folder))
        defer { site.stop() }
        let safari = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
        safari.open(try XCTUnwrap(URL(string: "http://localhost:\(site.port)/")))
        expectScreen(showing: (40, 160, 60), "the site opened at its first place", in: safari)
        let middle = safari.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
        middle.tap()
        expectScreen(showing: (40, 60, 200), "the tap took the site to its second place", in: safari)
        safari.coordinate(withNormalizedOffset: CGVector(dx: 0.0, dy: 0.5))
            .press(forDuration: 0.05, thenDragTo: safari.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.5)),
                   withVelocity: XCUIGestureVelocity(3000), thenHoldForDuration: 0)
        if !screenShows((40, 160, 60), within: 30) {
            let back = safari.buttons["BackButton"]
            let backWasEnabled = back.exists && back.isEnabled
            back.tap()
            let backButtonWorked = screenShows((40, 160, 60), within: 30)
            XCTFail("the swipe took the site back to its first place: it did not; Safari's Back button was "
                    + (backWasEnabled ? "enabled" : "not enabled") + ", and tapping it "
                    + (backButtonWorked ? "did" : "did not") + " take the site back")
        }
        safari.terminate()
    }

    private func screenShows(_ colour: (UInt8, UInt8, UInt8), within seconds: TimeInterval) -> Bool {
        let showing = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            (try? self.share(of: colour, in: XCUIScreen.main.screenshot().image)) ?? 0 > 0.3
        }, object: nil)
        return XCTWaiter.wait(for: [showing], timeout: seconds) == .completed
    }

    private func expectScreen(showing colour: (UInt8, UInt8, UInt8), _ meaning: String, in app: XCUIApplication) {
        if !screenShows(colour, within: 90) {
            let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            shot.lifetime = .keepAlways
            add(shot)
            print("after failing: \(app.debugDescription)")
            XCTFail("\(meaning): the screen does not show \(colour)")
        }
    }

    private func share(of colour: (UInt8, UInt8, UInt8), in image: UIImage) throws -> Double {
        let picture = try XCTUnwrap(image.cgImage)
        let wide = picture.width
        let high = picture.height
        var rgba = [UInt8](repeating: 0, count: wide * high * 4)
        let context = try XCTUnwrap(CGContext(data: &rgba, width: wide, height: high, bitsPerComponent: 8,
                                              bytesPerRow: wide * 4, space: CGColorSpaceCreateDeviceRGB(),
                                              bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.draw(picture, in: CGRect(x: 0, y: 0, width: wide, height: high))
        func near(_ found: UInt8, _ wanted: UInt8) -> Bool { abs(Int(found) - Int(wanted)) <= 3 }
        var matching = 0
        for at in stride(from: 0, to: rgba.count, by: 4)
        where near(rgba[at], colour.0) && near(rgba[at + 1], colour.1) && near(rgba[at + 2], colour.2) {
            matching += 1
        }
        return Double(matching) / Double(wide * high)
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
        XCTAssertEqual(XCTWaiter.wait(for: [matches], timeout: 15), .completed,
                       "expected \(text), found \(element.exists ? element.label : "no element")")
    }
}

final class TwoFingerGesture {
    enum Missing: Error, CustomStringConvertible {
        case piece(String)
        var description: String {
            switch self {
            case .piece(let name): "XCTest has no \(name) to synthesize a gesture of several fingers with"
            }
        }
    }

    private typealias MakeRecord = @convention(c) (AnyObject, Selector, NSString, Int) -> AnyObject
    private typealias MakePath = @convention(c) (AnyObject, Selector, CGPoint, Double) -> AnyObject
    private typealias MovePath = @convention(c) (AnyObject, Selector, CGPoint, Double) -> Void
    private typealias LiftPath = @convention(c) (AnyObject, Selector, Double) -> Void
    private typealias AddPath = @convention(c) (AnyObject, Selector, AnyObject) -> Void
    private typealias Synthesize = @convention(c) (AnyObject, Selector, AnyObject, @escaping @convention(block) (Bool, NSError?) -> Void) -> Void

    private let record: AnyObject

    init(name: String) throws {
        let recordClass: AnyClass = try Self.named("XCSynthesizedEventRecord")
        let make = NSSelectorFromString("initWithName:interfaceOrientation:")
        let allocated = try Self.allocate(recordClass)
        record = try Self.implementation(make, of: recordClass, as: MakeRecord.self)(
            allocated, make, name as NSString, UIInterfaceOrientation.portrait.rawValue)
    }

    func addFinger(from start: CGPoint, to end: CGPoint, seconds: Double) throws {
        let pathClass: AnyClass = try Self.named("XCPointerEventPath")
        let touch = NSSelectorFromString("initForTouchAtPoint:offset:")
        let move = NSSelectorFromString("moveToPoint:atOffset:")
        let lift = NSSelectorFromString("liftUpAtOffset:")
        let add = NSSelectorFromString("addPointerEventPath:")
        let path = try Self.implementation(touch, of: pathClass, as: MakePath.self)(
            try Self.allocate(pathClass), touch, start, 0)
        try Self.implementation(move, of: pathClass, as: MovePath.self)(path, move, end, seconds)
        try Self.implementation(lift, of: pathClass, as: LiftPath.self)(path, lift, seconds + 0.05)
        try Self.implementation(add, of: type(of: record), as: AddPath.self)(record, add, path)
    }

    func perform() throws {
        let device = XCUIDevice.shared
        let synthesizerName = NSSelectorFromString("eventSynthesizer")
        guard device.responds(to: synthesizerName),
              let synthesizer = device.perform(synthesizerName)?.takeUnretainedValue() else {
            throw Missing.piece("eventSynthesizer")
        }
        let synthesize = NSSelectorFromString("synthesizeEvent:completion:")
        let done = XCTestExpectation(description: "the fingers were synthesized")
        var failure: NSError?
        try Self.implementation(synthesize, of: type(of: synthesizer), as: Synthesize.self)(
            synthesizer, synthesize, record) { succeeded, error in
            if !succeeded { failure = error ?? NSError(domain: "TwoFingerGesture", code: 1) }
            done.fulfill()
        }
        XCTAssertEqual(XCTWaiter.wait(for: [done], timeout: 30), .completed)
        if let failure { throw failure }
    }

    private static func named(_ name: String) throws -> AnyClass {
        guard let found = NSClassFromString(name) else { throw Missing.piece(name) }
        return found
    }

    private static func allocate(_ type: AnyClass) throws -> AnyObject {
        guard let made = (type as AnyObject).perform(NSSelectorFromString("alloc"))?.takeUnretainedValue() else {
            throw Missing.piece("alloc for \(type)")
        }
        return made
    }

    private static func implementation<Function>(_ selector: Selector, of type: AnyClass,
                                                 as _: Function.Type) throws -> Function {
        guard let method = class_getInstanceMethod(type, selector) else {
            throw Missing.piece("\(NSStringFromSelector(selector)) on \(type)")
        }
        return unsafeBitCast(method_getImplementation(method), to: Function.self)
    }
}

final class HostServer {
    enum Failure: Error {
        case notListening(String)
        case noIdentity(OSStatus)
    }

    private static let reply = Data("HTTP/1.0 200 OK\r\nContent-Type: text/plain\r\nContent-Length: 13\r\n\r\nfrom the host".utf8)

    let port: UInt16
    private let listener: NWListener
    private let queue = DispatchQueue(label: "host-server")

    convenience init(tls identity: sec_identity_t?) throws {
        try self.init(tls: identity) { _ in Self.reply }
    }

    convenience init(site: URL) throws {
        try self.init(tls: nil) { asked in Self.file(asked, in: site) }
    }

    private static func file(_ asked: String, in site: URL) -> Data {
        let path = asked == "/" ? "/index.html" : asked
        let file = site.appendingPathComponent(String(path.dropFirst())).standardizedFileURL
        guard file.path.hasPrefix(site.standardizedFileURL.path + "/"), let body = try? Data(contentsOf: file) else {
            return Data("HTTP/1.0 404 Not Found\r\nContent-Length: 0\r\n\r\n".utf8)
        }
        let type = switch file.pathExtension {
        case "html": "text/html; charset=utf-8"
        case "json": "application/json"
        case "reb": "text/plain; charset=utf-8"
        case "wasm": "application/wasm"
        case "ttf": "font/ttf"
        default: "text/javascript"
        }
        let head = "HTTP/1.0 200 OK\r\nContent-Type: \(type)\r\nCache-Control: no-store\r\nContent-Length: \(body.count)\r\n\r\n"
        return Data(head.utf8) + body
    }

    private static func askedPath(in request: Data?) -> String {
        guard let request, let line = String(decoding: request, as: UTF8.self).split(separator: "\r\n").first else {
            return "/"
        }
        let parts = line.split(separator: " ")
        return parts.count >= 2 ? String(parts[1].split(separator: "?").first ?? "/") : "/"
    }

    private init(tls identity: sec_identity_t?, answer: @escaping (String) -> Data) throws {
        let parameters: NWParameters
        if let identity {
            let tls = NWProtocolTLS.Options()
            sec_protocol_options_set_local_identity(tls.securityProtocolOptions, identity)
            parameters = NWParameters(tls: tls)
        } else {
            parameters = .tcp
        }
        parameters.requiredInterfaceType = .loopback
        listener = try NWListener(using: parameters, on: .any)
        listener.newConnectionHandler = { [queue] connection in
            connection.start(queue: queue)
            connection.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { request, _, _, _ in
                connection.send(content: answer(Self.askedPath(in: request)),
                                completion: .contentProcessed { _ in connection.cancel() })
            }
        }
        let listening = DispatchSemaphore(value: 0)
        var failure: NWError?
        listener.stateUpdateHandler = { state in
            switch state {
            case .ready: listening.signal()
            case .failed(let error):
                failure = error
                listening.signal()
            default: break
            }
        }
        listener.start(queue: queue)
        guard listening.wait(timeout: .now() + 15) == .success, failure == nil, let bound = listener.port else {
            listener.cancel()
            throw Failure.notListening(failure.map { "\($0)" } ?? "no answer in 15 seconds")
        }
        port = bound.rawValue
    }

    func stop() {
        listener.cancel()
    }

    static func identity(from p12: URL) throws -> sec_identity_t {
        var imported: CFArray?
        let status = SecPKCS12Import(try Data(contentsOf: p12) as CFData,
                                     [kSecImportExportPassphrase as String: "jebol"] as CFDictionary, &imported)
        guard status == errSecSuccess, let items = imported as? [[String: Any]], let first = items.first,
              let found = first[kSecImportItemIdentity as String] else { throw Failure.noIdentity(status) }
        let identity = found as! SecIdentity
        var leaf: SecCertificate?
        SecIdentityCopyCertificate(identity, &leaf)
        let chain = (first[kSecImportItemCertChain as String] as? [SecCertificate] ?? [])
            .filter { certificate in leaf.map { !CFEqual($0, certificate) } ?? true }
        guard let made = sec_identity_create_with_certificates(identity, chain as CFArray) else {
            throw Failure.noIdentity(errSecParam)
        }
        return made
    }
}

struct ScriptLog {
    struct Line {
        let index: Int
        let text: String
    }

    enum Failure: Error, CustomStringConvertible {
        case notGiven
        case refused(String)

        var description: String {
            switch self {
            case .notGiven: return "the test runner was given no script log server"
            case .refused(let said): return said
            }
        }
    }

    private let address: URL

    init() throws {
        guard let given = ProcessInfo.processInfo.environment["JEBOL_HOST_LOG"], let address = URL(string: given) else {
            throw Failure.notGiven
        }
        self.address = address
    }

    func count() throws -> Int {
        Int(try ask("count", [])) ?? 0
    }

    func appInfo(_ app: String) throws -> String {
        try ask("appinfo", [URLQueryItem(name: "app", value: app)])
    }

    func line(of app: String, starting: String, from index: Int) throws -> Line {
        let answer = try ask("line", [URLQueryItem(name: "app", value: app), URLQueryItem(name: "starting", value: starting),
                                      URLQueryItem(name: "from", value: String(index))])
        let parts = answer.split(separator: "\t", maxSplits: 1).map(String.init)
        return Line(index: Int(parts[0]) ?? index, text: parts.count > 1 ? parts[1] : "")
    }

    func pair(of app: String, after start: String, from index: Int) throws -> CGVector {
        let printed = try line(of: app, starting: start, from: index).text
        let numbers = printed.dropFirst(start.count).split(separator: "x").compactMap { Double($0) }
        guard numbers.count == 2 else { throw Failure.refused("no pair in \(printed)") }
        return CGVector(dx: numbers[0], dy: numbers[1])
    }

    private func ask(_ path: String, _ query: [URLQueryItem]) throws -> String {
        var asked = URLComponents(url: address.appendingPathComponent(path), resolvingAgainstBaseURL: false)!
        asked.queryItems = query
        var request = URLRequest(url: asked.url!)
        request.timeoutInterval = 90
        let answered = DispatchSemaphore(value: 0)
        var result: Result<(Int, String), Error> = .failure(Failure.refused("no answer from \(asked.url!)"))
        URLSession.shared.dataTask(with: request) { data, response, error in
            if let error {
                result = .failure(error)
            } else {
                let status = (response as? HTTPURLResponse)?.statusCode ?? 0
                result = .success((status, String(decoding: data ?? Data(), as: UTF8.self)))
            }
            answered.signal()
        }.resume()
        answered.wait()
        let (status, text) = try result.get()
        guard status == 200 else { throw Failure.refused(text) }
        return text
    }
}
