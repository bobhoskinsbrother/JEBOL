import Foundation
import OSLog
import UIKit
@_implementationOnly import JebolEngine

struct NativeMessage {
    let runID: UInt64
    let kind: jebol_bridge_kind
    let bytes: Data

    var text: String { String(decoding: bytes, as: UTF8.self) }
}

final class NativeDelivery {
    private let condition = NSCondition()
    private let byteLimit: Int
    private let accept: (NativeMessage) -> Void
    private var pending: [NativeMessage] = []
    private var queuedBytes = 0
    private var scheduled = false

    init(byteLimit: Int = 8 * 1024 * 1024, accept: @escaping (NativeMessage) -> Void) {
        self.byteLimit = byteLimit
        self.accept = accept
    }

    func copyAndDispatch(runID: UInt64, kind: jebol_bridge_kind,
                         bytes: UnsafePointer<UInt8>?, count: Int) {
        let copied = count == 0 ? Data() : Data(bytes: bytes!, count: count)
        let message = NativeMessage(runID: runID, kind: kind, bytes: copied)
        let cost = count + 64
        precondition(!Thread.isMainThread && cost <= byteLimit)
        condition.lock()
        while queuedBytes + cost > byteLimit || pending.count >= 256 { condition.wait() }
        pending.append(message)
        queuedBytes += cost
        let dispatch = !scheduled
        scheduled = true
        condition.unlock()
        if dispatch { DispatchQueue.main.async { self.drain() } }
    }

    private func drain() {
        precondition(Thread.isMainThread)
        condition.lock()
        let batch = pending
        pending = []
        queuedBytes = 0
        scheduled = false
        condition.broadcast()
        condition.unlock()
        for message in batch { accept(message) }
    }
}

private func paintOffscreen(context: UnsafeMutableRawPointer?, drawing: UnsafePointer<UInt8>?, length: Int,
                            wide: Int32, high: Int32, rgba: UnsafeMutablePointer<UInt8>?) -> Int32 {
    guard let drawing, let rgba,
          let decoded = try? Drawing.decode(Data(bytes: drawing, count: length)),
          decoded.wide == Int(wide), decoded.high == Int(high) else { return 0 }
    let painted = PictureRenderer(font: CarriedFont.shared).renderOnWhite(decoded, scale: 1)
    painted.rgba.withUnsafeBufferPointer { rendered in
        rgba.update(from: rendered.baseAddress!, count: rendered.count)
    }
    return 1
}

private let fullStops: Set<Character> = [".", "\u{3002}", "\u{FF0E}", "\u{FF61}"]

private func asciiLabel(_ label: Substring) -> String? {
    if label.allSatisfy(\.isASCII) { return label.lowercased() }
    var components = URLComponents()
    components.host = String(label)
    guard let host = components.encodedHost, host.allSatisfy(\.isASCII), !host.contains("%"), !host.contains(".")
    else { return nil }
    return host
}

private func convertHostName(context: UnsafeMutableRawPointer?, name: UnsafePointer<UInt8>?, length: Int,
                             ascii: UnsafeMutablePointer<UInt8>?, capacity: Int) -> Int32 {
    guard let name, let ascii,
          let written = String(bytes: UnsafeBufferPointer(start: name, count: length), encoding: .utf8)
    else { return -1 }
    let labels = written.split(omittingEmptySubsequences: false) { fullStops.contains($0) }.map(asciiLabel)
    guard labels.allSatisfy({ $0 != nil }) else { return -1 }
    let converted = Array(labels.map { $0! }.joined(separator: ".").utf8)
    guard !converted.isEmpty, converted.count <= capacity else { return -1 }
    ascii.update(from: converted, count: converted.count)
    return Int32(converted.count)
}

private func receiveNativeMessage(context: UnsafeMutableRawPointer?, runID: UInt64,
                                  kind: jebol_bridge_kind, bytes: UnsafePointer<UInt8>?, count: Int) {
    let delivery = Unmanaged<NativeDelivery>.fromOpaque(context!).takeUnretainedValue()
    delivery.copyAndDispatch(runID: runID, kind: kind, bytes: bytes, count: count)
}

enum NativeRuntimeFailure: Error, LocalizedError {
    case unavailable(String)
    case refused

    var errorDescription: String? {
        switch self {
        case .unavailable(let reason): return reason
        case .refused: return "The native runtime refused the script."
        }
    }
}

final class NativeRuntime {
    static let shared = NativeRuntime()

    private static let scriptLog = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "script")
    private static let conclusionsWithoutFailure: Set = ["PRODUCED_VALUE", "QUIT_EARLY", "CANCELLED"]

    static let filesRoot: URL? = try? FileManager.default
        .url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        .appendingPathComponent("JEBOL", isDirectory: true)

    private var nextRunID: UInt64 = 0
    private var unfinishedLine = ""
    private var lastResult = ""
    private var observers: [(token: UUID, receive: (NativeMessage) -> Void)] = []
    private var startupError: String?
    private var memoryWarningObserver: NSObjectProtocol?
    private lazy var delivery = NativeDelivery { [weak self] message in self?.receive(message) }

    private init() {
        precondition(Thread.isMainThread)
        do {
            guard let root = Self.filesRoot else {
                throw NativeRuntimeFailure.unavailable("The app has no folder of its own for files.")
            }
            try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
            try Self.placeTestsTrust(beside: root)
            if let app = CarriedApp.toRun {
                Self.carry(app)
            }
            jebol_engine_paint_offscreen_with(paintOffscreen, nil)
            jebol_engine_code_images_with(decodeImage, encodeImage, nil)
            jebol_engine_convert_host_names_with(convertHostName, nil)
            jebol_engine_schedule_wakes_with(wakeScheduler, nil)
            let status = root.path.withCString { path in
                jebol_engine_start(path, 0, 4 * 1024 * 1024, receiveNativeMessage,
                                   Unmanaged.passUnretained(delivery).toOpaque())
            }
            if status != JEBOL_ENGINE_STARTED {
                startupError = "The native runtime could not start (\(status.rawValue))."
            }
        } catch {
            startupError = error.localizedDescription
        }
        memoryWarningObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didReceiveMemoryWarningNotification, object: nil, queue: .main
        ) { _ in
            CarriedFont.shared.dropFaces()
            CarriedFont.fixedWidth.dropFaces()
            _ = jebol_engine_memory_warning()
        }
    }

    func submit(_ source: String, at place: String = "") throws -> UInt64 {
        precondition(Thread.isMainThread)
        if let startupError { throw NativeRuntimeFailure.unavailable(startupError) }
        nextRunID += 1
        let bytes = Data(source.utf8)
        let placeBytes = Data(place.utf8)
        let accepted = bytes.withUnsafeBytes { buffer in
            placeBytes.withUnsafeBytes { placed in
                jebol_engine_submit_at(nextRunID, buffer.baseAddress, buffer.count, placed.baseAddress, placed.count)
            }
        }
        guard accepted != 0 else { throw NativeRuntimeFailure.refused }
        return nextRunID
    }

    func submitApp(_ source: String, at place: String) throws -> UInt64 {
        #if targetEnvironment(simulator)
        let page = openEditorsPage()
        let run = try submit(source, at: place)
        if let page {
            debugged = (run, page)
            page.begin { message in
                _ = message.withUnsafeBytes { jebol_engine_tell_debugger(run, $0.baseAddress, $0.count) }
            }
        }
        return run
        #else
        return try submit(source, at: place)
        #endif
    }

    #if targetEnvironment(simulator)
    private var debugged: (run: UInt64, page: EditorsPage)?

    private func openEditorsPage() -> EditorsPage? {
        guard startupError == nil, let app = CarriedApp.toRun, let page = DevServer.shared?.openEditorsPage() else {
            return nil
        }
        let described = Data("\(app.entry)\n\(page.folders)".utf8)
        let accepted = described.withUnsafeBytes { jebol_engine_debug_next($0.baseAddress, $0.count) }
        return accepted != 0 ? page : nil
    }

    private func tellEditor(of message: NativeMessage) {
        guard let debugged, debugged.run == message.runID else { return }
        if message.kind == JEBOL_BRIDGE_TO_EDITOR {
            debugged.page.take(message.bytes)
        } else if message.kind == JEBOL_BRIDGE_FINISHED {
            debugged.page.leave()
            self.debugged = nil
        }
    }
    #endif

    @discardableResult
    func reportViewport(width: Int, height: Int) -> Bool {
        precondition(Thread.isMainThread)
        guard startupError == nil, let wide = Int32(exactly: width), let high = Int32(exactly: height) else {
            return false
        }
        return jebol_engine_viewport(wide, high) != 0
    }

    @discardableResult
    func input(_ line: String, to runID: UInt64) -> Bool {
        precondition(Thread.isMainThread)
        guard startupError == nil else { return false }
        let bytes = Data(line.utf8)
        return bytes.withUnsafeBytes { buffer in
            jebol_engine_input(runID, buffer.baseAddress, buffer.count)
        } != 0
    }

    @discardableResult
    func answer(_ question: HostQuestion, with answer: HostAnswer) -> Bool {
        guard startupError == nil else { return false }
        return answer.bytes.withUnsafeBytes { buffer in
            jebol_engine_answer(question.runID, question.number, buffer.baseAddress, buffer.count)
        } != 0
    }

    @discardableResult
    func fire(_ kind: jebol_firing_kind, name: String = "") -> Bool {
        guard startupError == nil else { return false }
        let bytes = Data(name.utf8)
        return bytes.withUnsafeBytes { buffer in
            jebol_engine_fire(kind, buffer.baseAddress, buffer.count)
        } != 0
    }

    @discardableResult
    func stop(_ runID: UInt64) -> Bool {
        precondition(Thread.isMainThread)
        return jebol_engine_stop(runID) != 0
    }

    func observe(_ receive: @escaping (NativeMessage) -> Void) -> UUID {
        precondition(Thread.isMainThread)
        let token = UUID()
        observers.append((token, receive))
        return token
    }

    func removeObserver(_ token: UUID) {
        precondition(Thread.isMainThread)
        observers.removeAll { $0.token == token }
    }

    private func receive(_ message: NativeMessage) {
        precondition(Thread.isMainThread)
        switch message.kind {
        case JEBOL_BRIDGE_OUTPUT:
            logWholeLines(in: message.text)
            Self.printForDevTools(message.text)
        case JEBOL_BRIDGE_RESULT, JEBOL_BRIDGE_ERROR:
            lastResult = message.text
        case JEBOL_BRIDGE_FINISHED:
            logFailure(conclusion: message.text)
            logUnfinishedLine()
            lastResult = ""
        default: break
        }
        #if targetEnvironment(simulator)
        tellEditor(of: message)
        #endif
        for observer in observers { observer.receive(message) }
    }

    private func logFailure(conclusion: String) {
        guard !Self.conclusionsWithoutFailure.contains(conclusion) else { return }
        Self.printForDevTools((unfinishedLine.isEmpty ? "" : "\n") + lastResult + "\n")
        logUnfinishedLine()
        Self.scriptLog.error("\(self.lastResult, privacy: .public)")
    }

    private static func printForDevTools(_ text: String) {
        #if targetEnvironment(simulator)
        DevServer.shared?.say(text)
        #endif
    }

    private static func carry(_ app: CarriedApp) {
        app.folder.path.withCString { folder in
            (app.colour ?? "").withCString { colour in
                (app.look ?? "").withCString { look in
                    _ = jebol_engine_carry(folder, colour, look)
                }
            }
        }
    }

    private static func placeTestsTrust(beside root: URL) throws {
        let trust = root.deletingLastPathComponent().appendingPathComponent(root.lastPathComponent + "-trust.pem")
        try? FileManager.default.removeItem(at: trust)
        #if DEBUG
        if let pem = ProcessInfo.processInfo.environment["JEBOL_TRUST"] {
            try Data(pem.utf8).write(to: trust)
        }
        #endif
    }

    private func logWholeLines(in text: String) {
        let lines = (unfinishedLine + text).split(separator: "\n", omittingEmptySubsequences: false)
        unfinishedLine = String(lines.last ?? "")
        for line in lines.dropLast() { Self.scriptLog.notice("\(String(line), privacy: .public)") }
    }

    private func logUnfinishedLine() {
        guard !unfinishedLine.isEmpty else { return }
        Self.scriptLog.notice("\(self.unfinishedLine, privacy: .public)")
        unfinishedLine = ""
    }
}
