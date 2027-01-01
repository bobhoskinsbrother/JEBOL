import Combine
import Foundation
@_implementationOnly import JebolEngine

final class RuntimeModel: ObservableObject {
    @Published var source = "1 + 2"
    @Published private(set) var result = ""
    @Published private(set) var output = ""
    @Published private(set) var status = "Ready"
    @Published private(set) var isRunning = false
    @Published private(set) var picture: NativeMessage?
    @Published private(set) var drawing: Drawing?
    @Published private(set) var typing = Typing.released
    private(set) var runID: UInt64?
    @Published private(set) var appSource = ""
    @Published private(set) var place = ""
    var resumePlace = ""

    private struct Job {
        let runID: UInt64
        let complete: (Bool) -> Void
    }

    private let runtime: NativeRuntime
    private var observation: UUID?
    private var job: Job?
    private var pendingForeground: String?
    private var pendingStart: (() throws -> String)?
    private var needsRestart = true
    private var isSurfaceHidden = false

    init(runtime: NativeRuntime = .shared) {
        precondition(Thread.isMainThread)
        self.runtime = runtime
        observation = runtime.observe { [weak self] message in self?.receive(message) }
    }

    deinit {
        if let observation {
            let runtime = runtime
            DispatchQueue.main.async { runtime.removeObserver(observation) }
        }
    }

    func activate() {
        if isSurfaceHidden {
            isSurfaceHidden = false
            if input("visible 1") { return }
        }
        if needsRestart { foreground() }
    }

    func foreground() {
        precondition(Thread.isMainThread)
        needsRestart = false
        if let job {
            pendingForeground = source
            runtime.stop(job.runID)
            status = "Stopping background job"
        } else {
            startApp(source)
        }
    }

    func startAgain(readingSource: @escaping () throws -> String) {
        precondition(Thread.isMainThread)
        pendingStart = readingSource
        pendingForeground = nil
        if let job { runtime.stop(job.runID) }
        stop()
        startAgainOnceStopped()
    }

    private func startAgainOnceStopped() {
        guard job == nil, !isRunning, let readSource = pendingStart else { return }
        pendingStart = nil
        do {
            source = try readSource()
            resumePlace = ""
            isSurfaceHidden = false
            foreground()
        } catch {
            status = error.localizedDescription
        }
    }

    func background() {
        precondition(Thread.isMainThread)
        if job == nil, drawing != nil, input("visible 0") {
            isSurfaceHidden = true
            return
        }
        needsRestart = true
        if job == nil { stop() }
    }

    func stop() {
        precondition(Thread.isMainThread)
        if let runID, isRunning, runtime.stop(runID) { status = "Stopping" }
    }

    @discardableResult
    func input(_ line: String) -> Bool {
        precondition(Thread.isMainThread)
        guard let runID, isRunning else { return false }
        return runtime.input(line, to: runID)
    }

    func beginJob(_ source: String, complete: @escaping (Bool) -> Void) throws {
        precondition(Thread.isMainThread)
        guard job == nil else { throw NativeRuntimeFailure.refused }
        let run = try runtime.submit(source)
        job = Job(runID: run, complete: complete)
    }

    private func startApp(_ source: String) {
        do {
            runID = try runtime.submitApp(source, at: resumePlace)
            appSource = source
            place = resumePlace
            resumePlace = ""
            result = ""
            output = ""
            picture = nil
            drawing = nil
            typing = .released
            status = "Running"
            isRunning = true
        } catch {
            status = error.localizedDescription
            isRunning = false
        }
    }

    private func receive(_ message: NativeMessage) {
        precondition(Thread.isMainThread)
        if let job, message.runID == job.runID, message.kind == JEBOL_BRIDGE_FINISHED {
            self.job = nil
            job.complete(message.text == "PRODUCED_VALUE" || message.text == "QUIT_EARLY")
            if let pendingForeground {
                self.pendingForeground = nil
                startApp(pendingForeground)
            }
            startAgainOnceStopped()
        }
        guard message.runID == runID else { return }
        switch message.kind {
        case JEBOL_BRIDGE_OUTPUT:
            let tail = (output + message.text).unicodeScalars.suffix(32_768)
            output = String(String.UnicodeScalarView(tail))
        case JEBOL_BRIDGE_RESULT: result = message.text
        case JEBOL_BRIDGE_DRAW:
            picture = message
            do {
                drawing = try Drawing.decode(message.bytes)
            } catch {
                drawing = nil
                status = "The picture could not be read: \(error)"
            }
        case JEBOL_BRIDGE_TYPING: typing = Typing(said: message.text)
        case JEBOL_BRIDGE_PLACE: place = message.text
        case JEBOL_BRIDGE_ERROR: status = message.text
        case JEBOL_BRIDGE_FINISHED:
            status = message.text
            isRunning = false
            typing = .released
            startAgainOnceStopped()
        default: break
        }
    }
}
