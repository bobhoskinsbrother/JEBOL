import Foundation
import QuickLook
import UIKit
import UniformTypeIdentifiers
@_implementationOnly import JebolEngine

struct HostQuestion {
    let runID: UInt64
    let number: UInt32
    let kind: jebol_question_kind
    let text: String

    init?(_ message: NativeMessage) {
        guard message.kind == JEBOL_BRIDGE_QUESTION, message.bytes.count >= 8 else { return nil }
        let bytes = [UInt8](message.bytes)
        func word(at start: Int) -> UInt32 {
            bytes[start..<start + 4].reversed().reduce(0) { $0 << 8 | UInt32($1) }
        }
        runID = message.runID
        number = word(at: 0)
        kind = jebol_question_kind(rawValue: word(at: 4))
        text = String(decoding: bytes[8...], as: UTF8.self)
    }
}

enum HostAnswer: Equatable {
    case nothing
    case given(String)
    case refused(String)
    case timedOut

    var bytes: Data {
        switch self {
        case .timedOut: return Data([UInt8(JEBOL_ANSWER_TIMED_OUT.rawValue)])
        case .nothing: return Data([UInt8(JEBOL_ANSWER_NOTHING.rawValue)])
        case .given(let text): return Data([UInt8(JEBOL_ANSWER_GIVEN.rawValue)]) + Data(text.utf8)
        case .refused(let reason): return Data([UInt8(JEBOL_ANSWER_REFUSED.rawValue)]) + Data(reason.utf8)
        }
    }
}

final class HostQuestions: NSObject {
    static let shared = HostQuestions()

    private var colourReply: ((HostAnswer) -> Void)?
    private var swipingColourAway = false
    private var pickReply: (([URL]) -> Void)?
    private var previewed: URL?

    func install() {
        precondition(Thread.isMainThread)
        _ = NativeRuntime.shared.observe { message in
            guard let question = HostQuestion(message) else { return }
            self.answer(question) { NativeRuntime.shared.answer(question, with: $0) }
        }
    }

    func answer(_ question: HostQuestion, reply: @escaping (HostAnswer) -> Void) {
        switch question.kind {
        case JEBOL_QUESTION_CLIPBOARD_READ:
            guard UIApplication.shared.applicationState != .background else { return reply(.nothing) }
            reply(.given(UIPasteboard.general.string ?? ""))
        case JEBOL_QUESTION_CLIPBOARD_WRITE:
            UIPasteboard.general.string = question.text
            reply(.given(""))
        case JEBOL_QUESTION_BROWSE:
            browse(question.text, reply: reply)
        case JEBOL_QUESTION_PASSWORD:
            askForPassword(reply: reply)
        case JEBOL_QUESTION_COLOUR:
            chooseColour(suggested: question.text, reply: reply)
        case JEBOL_QUESTION_FILES:
            chooseFiles(question.text.components(separatedBy: "\n"), reply: reply)
        case JEBOL_QUESTION_NOTIFY:
            ScriptNotifications.shared.show(question.text, reply: reply)
        case JEBOL_QUESTION_TAKE_BACK_NOTIFICATION:
            ScriptNotifications.shared.takeBack(question.text)
            reply(.given(""))
        case JEBOL_QUESTION_LOCATION_READ:
            ScriptLocation.shared.read(question.text, reply: reply)
        case JEBOL_QUESTION_LOCATION_WATCH:
            ScriptLocation.shared.watch(question.text, reply: reply)
        case JEBOL_QUESTION_LOCATION_STOP:
            ScriptLocation.shared.stop(question.text)
            reply(.given(""))
        case JEBOL_QUESTION_CAMERA_LIST:
            ScriptCamera.shared.list(reply: reply)
        case JEBOL_QUESTION_CAMERA_OPEN:
            ScriptCamera.shared.open(question.text, reply: reply)
        case JEBOL_QUESTION_CAMERA_STOP:
            ScriptCamera.shared.stop(question.text)
            reply(.given(""))
        case JEBOL_QUESTION_MIDI_LIST:
            ScriptMidi.shared.list(reply: reply)
        case JEBOL_QUESTION_MIDI_OPEN:
            ScriptMidi.shared.open(question.text, reply: reply)
        case JEBOL_QUESTION_MIDI_SEND:
            ScriptMidi.shared.send(question.text, reply: reply)
        case JEBOL_QUESTION_MIDI_CLOSE:
            ScriptMidi.shared.close(question.text)
            reply(.given(""))
        case JEBOL_QUESTION_FOLDER:
            present(UIDocumentPickerViewController(forOpeningContentTypes: [.folder]), pickingFolder: true,
                    reply: reply)
        default:
            reply(.refused("this app cannot answer a question of kind \(question.kind.rawValue)"))
        }
    }

    static func spell(_ colour: UIColor) -> String {
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        colour.getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        return [red, green, blue].map { String(Int(($0.clamped * 255).rounded())) }.joined(separator: " ")
    }

    static func read(colour spelt: String) -> UIColor? {
        let parts = spelt.split(separator: " ").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        return UIColor(red: CGFloat(parts[0]) / 255, green: CGFloat(parts[1]) / 255,
                       blue: CGFloat(parts[2]) / 255, alpha: 1)
    }

    private func browse(_ target: String, reply: @escaping (HostAnswer) -> Void) {
        if target.hasPrefix("/") {
            guard let presenter = topController() else { return reply(.refused("no screen to show a file on")) }
            previewed = URL(fileURLWithPath: target)
            let preview = QLPreviewController()
            preview.dataSource = self
            presenter.present(preview, animated: true)
            return reply(.given(""))
        }
        guard let url = URL(string: target) else { return reply(.nothing) }
        UIApplication.shared.open(url) { opened in reply(opened ? .given("") : .nothing) }
    }

    private func askForPassword(reply: @escaping (HostAnswer) -> Void) {
        guard let presenter = topController() else { return reply(.refused("no screen to ask for a password on")) }
        let alert = UIAlertController(title: "Password", message: nil, preferredStyle: .alert)
        alert.addTextField { field in
            field.isSecureTextEntry = true
            field.accessibilityIdentifier = "password"
        }
        alert.addAction(UIAlertAction(title: "Cancel", style: .cancel) { _ in reply(.nothing) })
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in
            reply(.given(alert.textFields?.first?.text ?? ""))
        })
        presenter.present(alert, animated: true)
    }

    private func chooseColour(suggested: String, reply: @escaping (HostAnswer) -> Void) {
        guard let presenter = topController() else { return reply(.refused("no screen to choose a colour on")) }
        let picker = UIColorPickerViewController()
        picker.supportsAlpha = false
        picker.selectedColor = HostQuestions.read(colour: suggested) ?? .white
        picker.delegate = self
        colourReply = reply
        swipingColourAway = false
        presenter.present(picker, animated: true)
        picker.presentationController?.delegate = self
    }

    private func chooseFiles(_ lines: [String], reply: @escaping (HostAnswer) -> Void) {
        guard lines.count >= 4 else { return reply(.refused("a request for files needs four lines")) }
        if lines[0] == "save" {
            let name = lines[2].isEmpty ? "untitled" : lines[2]
            let blank = FileManager.default.temporaryDirectory
                .appendingPathComponent(UUID().uuidString, isDirectory: true)
                .appendingPathComponent(name)
            do {
                try FileManager.default.createDirectory(at: blank.deletingLastPathComponent(),
                                                        withIntermediateDirectories: true)
                try Data().write(to: blank)
            } catch {
                return reply(.refused("a file to save could not be made: \(error.localizedDescription)"))
            }
            return present(UIDocumentPickerViewController(forExporting: [blank], asCopy: false), pickingFolder: false,
                           reply: reply)
        }
        let picker = UIDocumentPickerViewController(
            forOpeningContentTypes: PickedDocuments.contentTypes(from: Array(lines.dropFirst(4))))
        picker.allowsMultipleSelection = lines[1] == "many"
        present(picker, pickingFolder: false, reply: reply)
    }

    private func present(_ picker: UIDocumentPickerViewController, pickingFolder: Bool,
                         reply: @escaping (HostAnswer) -> Void) {
        guard let presenter = topController() else { return reply(.refused("no screen to pick a document on")) }
        picker.delegate = self
        pickReply = { urls in
            let paths = urls.map { PickedDocuments.shared.keep($0, isFolder: pickingFolder).path }
            reply(paths.isEmpty ? .nothing : .given(paths.joined(separator: "\n")))
        }
        presenter.present(picker, animated: true)
    }

    func dismissAll() {
        colourReply = nil
        pickReply = nil
        guard let root = rootController(), root.presentedViewController != nil else { return }
        root.dismiss(animated: false)
    }

    private func topController() -> UIViewController? {
        var top = rootController()
        while let shown = top?.presentedViewController { top = shown }
        return top
    }

    private func rootController() -> UIViewController? {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .rootViewController
    }
}

extension HostQuestions: UIColorPickerViewControllerDelegate {
    func colorPickerViewControllerDidFinish(_ picker: UIColorPickerViewController) {
        answerColour(swipingColourAway ? .nothing : .given(HostQuestions.spell(picker.selectedColor)))
    }

    private func answerColour(_ answer: HostAnswer) {
        swipingColourAway = false
        colourReply?(answer)
        colourReply = nil
    }
}

extension HostQuestions: UIAdaptivePresentationControllerDelegate {
    func presentationControllerWillDismiss(_ presentationController: UIPresentationController) {
        guard presentationController.presentedViewController is UIColorPickerViewController else { return }
        swipingColourAway = true
        presentationController.presentedViewController.transitionCoordinator?.notifyWhenInteractionChanges { context in
            if context.isCancelled { self.swipingColourAway = false }
        }
    }

    func presentationControllerDidDismiss(_ presentationController: UIPresentationController) {
        guard presentationController.presentedViewController is UIColorPickerViewController else { return }
        answerColour(.nothing)
    }
}

extension HostQuestions: UIDocumentPickerDelegate {
    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        pickReply?(urls)
        pickReply = nil
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        pickReply?([])
        pickReply = nil
    }
}

extension HostQuestions: QLPreviewControllerDataSource {
    func numberOfPreviewItems(in controller: QLPreviewController) -> Int {
        previewed == nil ? 0 : 1
    }

    func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem {
        previewed! as NSURL
    }
}

private extension CGFloat {
    var clamped: CGFloat { Swift.min(Swift.max(self, 0), 1) }
}
