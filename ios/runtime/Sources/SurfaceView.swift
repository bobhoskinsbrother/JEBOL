import SwiftUI
import UIKit

enum SurfaceInput {
    static func pointer(_ change: String, id: Int, at point: CGPoint, millis: Int, byTouch: Bool,
                        modifiers: UIKeyModifierFlags) -> String {
        [
            "pointer", change, String(id), String(millis), String(Double(point.x)), String(Double(point.y)),
            flag(byTouch), flag(modifiers.contains(.control)), flag(modifiers.contains(.shift)),
        ].joined(separator: " ")
    }

    static func typed(_ text: String) -> String { "typed " + text }

    static func key(_ name: String, held: UIKeyModifierFlags = []) -> String {
        "key " + name + " " + flag(held.contains(.control)) + " " + flag(held.contains(.shift))
    }

    static func keyboard(high: Int) -> String { "keyboard " + String(max(0, high)) }

    static let swipeDistance: CGFloat = 60

    static func navigate(_ direction: String) -> String { "navigate " + direction }

    static func namedKey(_ code: UIKeyboardHIDUsage) -> String? {
        switch code {
        case .keyboardLeftArrow: "left"
        case .keyboardRightArrow: "right"
        case .keyboardUpArrow: "up"
        case .keyboardDownArrow: "down"
        case .keyboardPageUp: "page-up"
        case .keyboardPageDown: "page-down"
        case .keyboardHome: "home"
        case .keyboardEnd: "end"
        case .keyboardDeleteForward: "delete"
        case .keyboardInsert: "insert"
        case .keyboardTab: "tab"
        default: nil
        }
    }

    private static func flag(_ set: Bool) -> String { set ? "1" : "0" }
}

enum Typing {
    case released, plain, password

    init(said: String) {
        switch said {
        case "take": self = .plain
        case "password": self = .password
        default: self = .released
        }
    }
}

final class SurfaceView: UIView, UIKeyInput {
    var drawing: Drawing? {
        didSet { setNeedsDisplay() }
    }
    var measured: (CGSize) -> Void = { _ in }
    var report: (String) -> Void = { _ in }
    var typing = Typing.released {
        didSet {
            guard typing != oldValue else { return }
            if typing == .released {
                resignFirstResponder()
            } else if isFirstResponder {
                reloadInputViews()
            } else {
                becomeFirstResponder()
            }
        }
    }
    private var reportedSize: CGSize = .zero
    private var reportedKeyboard = 0
    private var touchIDs: [ObjectIdentifier: Int] = [:]
    private var nextTouchID = 1
    private let renderer = PictureRenderer(font: CarriedFont.shared)

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .white
        contentMode = .redraw
        isMultipleTouchEnabled = true
        isAccessibilityElement = true
        accessibilityIdentifier = "surface"
        for edge in [UIRectEdge.left, .right] {
            let swipe = UIScreenEdgePanGestureRecognizer(target: self, action: #selector(swipedFromEdge(_:)))
            swipe.edges = edge
            addGestureRecognizer(swipe)
        }
        NotificationCenter.default.addObserver(self, selector: #selector(keyboardMoved(_:)),
                                               name: UIResponder.keyboardWillChangeFrameNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(keyboardMoved(_:)),
                                               name: UIResponder.keyboardWillHideNotification, object: nil)
    }

    required init?(coder: NSCoder) {
        nil
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        if bounds.size != reportedSize, bounds.width >= 1, bounds.height >= 1 {
            reportedSize = bounds.size
            measured(bounds.size)
        }
    }

    override func draw(_ rect: CGRect) {
        guard let drawing, let context = UIGraphicsGetCurrentContext() else { return }
        renderer.paint(drawing, in: context)
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        for touch in touches {
            touchIDs[ObjectIdentifier(touch)] = nextTouchID
            nextTouchID = nextTouchID == Int(Int32.max) ? 1 : nextTouchID + 1
        }
        reportTouches(touches, as: "down", with: event)
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        reportTouches(touches, as: "move", with: event)
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        reportTouches(touches, as: "up", with: event)
        forget(touches)
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        reportTouches(touches, as: "cancel", with: event)
        forget(touches)
    }

    private func reportTouches(_ touches: Set<UITouch>, as change: String, with event: UIEvent?) {
        let modifiers = event?.modifierFlags ?? []
        for touch in touches {
            guard let id = touchIDs[ObjectIdentifier(touch)] else { continue }
            report(SurfaceInput.pointer(change, id: id, at: touch.location(in: self),
                                        millis: Int(touch.timestamp * 1000),
                                        byTouch: touch.type != .indirectPointer, modifiers: modifiers))
        }
    }

    private func forget(_ touches: Set<UITouch>) {
        for touch in touches { touchIDs.removeValue(forKey: ObjectIdentifier(touch)) }
    }

    override var canBecomeFirstResponder: Bool { typing != .released }

    var hasText: Bool { true }

    func insertText(_ text: String) {
        report(SurfaceInput.typed(text))
    }

    func deleteBackward() {
        report(SurfaceInput.key("backspace"))
    }

    var isSecureTextEntry: Bool {
        get { typing == .password }
        set { _ = newValue }
    }

    var autocorrectionType: UITextAutocorrectionType {
        get { .no }
        set { _ = newValue }
    }

    var autocapitalizationType: UITextAutocapitalizationType {
        get { .none }
        set { _ = newValue }
    }

    override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) {
        var unheard = Set<UIPress>()
        for press in presses {
            if let key = press.key, let name = SurfaceInput.namedKey(key.keyCode) {
                report(SurfaceInput.key(name, held: key.modifierFlags))
            } else {
                unheard.insert(press)
            }
        }
        if !unheard.isEmpty { super.pressesBegan(unheard, with: event) }
    }

    @objc private func swipedFromEdge(_ swipe: UIScreenEdgePanGestureRecognizer) {
        guard swipe.state == .ended else { return }
        let moved = swipe.translation(in: self).x
        if swipe.edges == .left, moved >= SurfaceInput.swipeDistance {
            report(SurfaceInput.navigate("back"))
        } else if swipe.edges == .right, moved <= -SurfaceInput.swipeDistance {
            report(SurfaceInput.navigate("forward"))
        }
    }

    @objc private func keyboardMoved(_ notification: Notification) {
        guard let window,
              let frame = notification.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else { return }
        let hidden = notification.name == UIResponder.keyboardWillHideNotification
        let covered = hidden ? 0 : max(0, convert(bounds, to: window).maxY - frame.minY)
        let high = Int(covered.rounded())
        if high != reportedKeyboard {
            reportedKeyboard = high
            report(SurfaceInput.keyboard(high: high))
        }
    }
}

struct Surface: UIViewRepresentable {
    let drawing: Drawing?
    let typing: Typing
    let measured: (CGSize) -> Void
    let report: (String) -> Void

    func makeUIView(context: Context) -> SurfaceView {
        SurfaceView(frame: .zero)
    }

    func updateUIView(_ view: SurfaceView, context: Context) {
        view.measured = measured
        view.report = report
        view.drawing = drawing
        view.typing = typing
    }
}
