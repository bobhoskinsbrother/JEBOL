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
