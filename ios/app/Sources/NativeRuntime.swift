import Foundation
import UIKit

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

    private var nextRunID: UInt64 = 0
    private var observers: [UUID: (NativeMessage) -> Void] = [:]
    private var startupError: String?
    private var memoryWarningObserver: NSObjectProtocol?
    private lazy var delivery = NativeDelivery { [weak self] message in self?.receive(message) }

    private init() {
        precondition(Thread.isMainThread)
        do {
            let root = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                                   appropriateFor: nil, create: true)
                .appendingPathComponent("JEBOL", isDirectory: true)
            try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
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
        ) { _ in _ = jebol_engine_memory_warning() }
    }

    func submit(_ source: String) throws -> UInt64 {
        precondition(Thread.isMainThread)
        if let startupError { throw NativeRuntimeFailure.unavailable(startupError) }
        nextRunID += 1
        let bytes = Data(source.utf8)
        let accepted = bytes.withUnsafeBytes { buffer in
            jebol_engine_submit(nextRunID, buffer.baseAddress, buffer.count)
        }
        guard accepted != 0 else { throw NativeRuntimeFailure.refused }
        return nextRunID
    }

    @discardableResult
    func reportViewport(width: Int, height: Int) -> Bool {
        precondition(Thread.isMainThread)
        guard startupError == nil, let wide = Int32(exactly: width), let high = Int32(exactly: height) else {
            return false
        }
        return jebol_engine_viewport(wide, high) != 0
    }

    @discardableResult
    func stop(_ runID: UInt64) -> Bool {
        precondition(Thread.isMainThread)
        return jebol_engine_stop(runID) != 0
    }

    func observe(_ receive: @escaping (NativeMessage) -> Void) -> UUID {
        precondition(Thread.isMainThread)
        let token = UUID()
        observers[token] = receive
        return token
    }

    func removeObserver(_ token: UUID) {
        precondition(Thread.isMainThread)
        observers.removeValue(forKey: token)
    }

    private func receive(_ message: NativeMessage) {
        precondition(Thread.isMainThread)
        for observer in Array(observers.values) { observer(message) }
    }
}
