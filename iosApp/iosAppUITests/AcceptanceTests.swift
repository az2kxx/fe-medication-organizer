import XCTest

@MainActor
final class AcceptanceTests: XCTestCase {
    private let app = XCUIApplication()

    func testPolishLargeTextAndHighContrast() throws {
        try checkDemo(polish: true)
    }

    func testEnglishDefaultText() throws {
        try checkDemo(polish: false)
    }

    private func checkDemo(polish: Bool) throws {
        continueAfterFailure = false
        app.launchEnvironment = ["ELCOMP_API_MODE": "MOCK", "ELCOMP_MOCK_SCENARIO": "NORMAL"]
        // NSArgumentDomain overrides the demo record only for this launch.
        let large = #""{\"simplifiedMode\":true,\"textScale\":200,\"highContrast\":true}""#
        let normal = #""{\"simplifiedMode\":false,\"textScale\":100,\"highContrast\":false}""#
        app.launchArguments = [
            "-AppleLanguages", polish ? "(pl)" : "(en)",
            "-AppleLocale", polish ? "pl_PL" : "en_US",
            "-com.elcomp.medicationorganizer.demo.accessibility.v1", polish ? large : normal,
        ]
        app.launch()
        let start = button("welcome-start", polish ? "Wypróbuj demo" : "Try the demo")
        try audit()
        start.tap()

        let history = button("tab-history", polish ? "Historia" : "History")
        XCTAssertTrue(app.buttons["tab-today"].isSelected)
        XCTAssertTrue(app.otherElements["screen-today"].waitForExistence(timeout: 5))
        if polish {
            XCTAssertGreaterThan(history.frame.minY, app.buttons["tab-today"].frame.minY)
        }
        try audit()
        history.tap()
        let change = button("history-edit-range", polish ? "Zmień zakres dat" : "Change date range")
        XCTAssertTrue(history.isSelected)
        try audit()
        change.tap()
        let recent = button("history-recent", polish ? "Ostatnie 7 dni według daty urządzenia" : "Last 7 days by device date")
        XCTAssertEqual(app.textViews["history-from"].label, polish ? "Od (RRRR-MM-DD)" : "From (YYYY-MM-DD)")
        XCTAssertEqual(app.textViews["history-to"].label, polish ? "Do (RRRR-MM-DD)" : "To (YYYY-MM-DD)")
        try audit()
        recent.tap()
        XCTAssertTrue(change.waitForExistence(timeout: 5))
        app.buttons["tab-today"].tap()
        let plan = button("today-open-plan", polish ? "Otwórz plan dawek" : "Open dose plan")
        plan.tap()
        XCTAssertTrue(app.otherElements["screen-plan"].waitForExistence(timeout: 5))
        // With a dose today and large text only the top edge of its card may be in the viewport.
        let card = app.otherElements.matching(NSPredicate(format: "identifier BEGINSWITH 'plan-dose-'")).firstMatch
        if card.exists && card.frame.height < 44 {
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.65))
            let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.47))
            start.press(forDuration: 0.1, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.3)
            XCTAssertGreaterThanOrEqual(card.frame.height, 44)
        }
        try audit()
        let previous = button("plan-previous", polish ? "Poprzedni dzień" : "Previous day")
        let range = app.descendants(matching: .any)["plan-range"]
        let original = range.label
        XCTAssertFalse(original.isEmpty)
        previous.tap()
        // The plan uses local calendar dates without a time component.
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "yyyy-MM-dd"
        let day = try XCTUnwrap(formatter.date(from: original))
        XCTAssertEqual(range.label, formatter.string(from: day.addingTimeInterval(-86400)))
        button("plan-today", polish ? "Dzisiaj" : "Today").tap()
        XCTAssertEqual(range.label, original)

        app.buttons["tab-today"].tap()
        button("today-open-settings", polish ? "Ustawienia" : "Settings").tap()
        XCTAssertTrue(app.otherElements["screen-settings"].waitForExistence(timeout: 5))
        // Check the switches before scrolling to the end of settings.
        let simplified = app.switches["preferences-simplified"]
        reveal(simplified, label: polish ? "Tryb uproszczony" : "Simplified mode")
        XCTAssertEqual(simplified.isSelected, polish)
        let contrast = app.switches["preferences-high-contrast"]
        reveal(contrast, label: polish ? "Wysoki kontrast" : "High contrast")
        XCTAssertEqual(contrast.isSelected, polish)
        let scale = polish ? 200 : 100
        XCTAssertTrue(button("preferences-text-\(scale)", "\(scale)%").isSelected)
        let signOut = button("settings-sign-out", polish ? "Wyloguj się" : "Sign out")
        try audit()
        signOut.tap()
        XCTAssertTrue(app.otherElements["auth-login"].waitForExistence(timeout: 5))
    }

    private func audit() throws {
        try app.performAccessibilityAudit(for: [.sufficientElementDescription, .trait, .hitRegion, .textClipped, .contrast])
    }

    private func button(_ id: String, _ label: String) -> XCUIElement {
        let control = app.buttons[id]
        reveal(control, label: label)
        return control
    }

    private func reveal(_ control: XCUIElement, label: String) {
        for _ in 0..<6 {
            if control.waitForExistence(timeout: 2), control.isHittable,
               control.frame.height >= 44, !control.label.isEmpty { break }
            // End the drag at rest so the next tap activates the control instead of stopping a fling.
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.68))
            let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.32))
            start.press(forDuration: 0.1, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.3)
        }
        XCTAssertTrue(control.isHittable, label)
        XCTAssertEqual(control.label, label)
        XCTAssertGreaterThanOrEqual(control.frame.height, 44, label)
        XCTAssertGreaterThanOrEqual(control.frame.width, 44, label)
    }
}

@MainActor
final class MedicationKeyboardTests: XCTestCase {
    func testDecimalKeyboardLeavesUnitReachable() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchEnvironment = ["ELCOMP_API_MODE": "MOCK", "ELCOMP_MOCK_SCENARIO": "EMPTY"]
        app.launchArguments = ["-AppleLanguages", "(pl)", "-AppleLocale", "pl_PL"]
        app.launch()
        XCTAssertTrue(app.buttons["welcome-start"].waitForExistence(timeout: 10))
        app.buttons["welcome-start"].tap()
        app.buttons["tab-medications"].tap()
        app.buttons["medications-add"].tap()
        let amount = app.textViews["medication-dose-amount"]
        amount.tap()
        app.typeText("0,5")
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 3))
        let unit = app.textViews["medication-dose-unit"]
        XCTAssertTrue(unit.isHittable)
        XCTAssertLessThanOrEqual(unit.frame.maxY, app.buttons["tab-medications"].frame.minY)
        unit.tap()
        app.typeText("ml")
        XCTAssertEqual(unit.value as? String, "ml")
        XCTAssertEqual(amount.value as? String, "0,5")
    }
}
