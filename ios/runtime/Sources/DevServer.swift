#if targetEnvironment(simulator)
import Foundation
import SwiftUI

struct ServedFiles {
    let start: String
    let checksums: [String: String]
}

enum DevServerFailure: Error {
    case refused(String)
}

final class DevServer: NSObject, ObservableObject {
    static let missed = "no dev server is there, so this is the app that was installed"
    static let shared = ProcessInfo.processInfo.environment["JEBOL_DEV_SERVER"]
        .flatMap { Int($0) }
        .map { DevServer(port: $0, folder: cachesFolder) }

    private static let start = "jebol-dev/start"
    private static let debugged = "jebol-dev/debugged"
    private static let list = "jebol-dev/files"
    private static let changes = "jebol-dev/changes?start="
    private static let secondsToAnswer: TimeInterval = 20
    private static let secondsToListen: TimeInterval = 7 * 24 * 60 * 60
    private static let cachesFolder = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("jebol-dev-server", isDirectory: true)

    @Published var problem: String?
    let folder: URL
    private let address: URL
    private let being: URL
    private let asking = URLSession(configuration: .ephemeral)
    private lazy var listening = makeListeningSession()
    private var standing: ServedFiles?
    private var start: String?
    private var listeningTo: URLSessionDataTask?
    private var events = DevServerEvents()
    private var startsAgain: () -> Void = {}

    init(port: Int, folder: URL) {
        address = URL(string: "http://127.0.0.1:\(port)/")!
        self.folder = folder.appendingPathComponent("app", isDirectory: true)
        being = folder.appendingPathComponent("being-fetched", isDirectory: true)
    }

    func serve(_ carried: CarriedApp) -> CarriedApp? {
        do {
            try stand(fetch())
        } catch {
            say(Self.missed + "\n")
            return nil
        }
        var served = carried
        served.folder = folder
        return served
    }

    func say(_ text: String) {
        FileHandle.standardOutput.write(Data(text.utf8))
    }

    func fetch() throws -> ServedFiles {
        let start = try readStart()
        let listed = try text(at: Self.list)
        try? FileManager.default.removeItem(at: being)
        try FileManager.default.createDirectory(at: being, withIntermediateDirectories: true)
        var checksums: [String: String] = [:]
        for line in listed.split(separator: "\n") {
            let parts = line.split(separator: " ", maxSplits: 1).map(String.init)
            guard parts.count == 2, let name = parts[1].removingPercentEncoding else {
                throw DevServerFailure.refused("the list of files has the line \(line)")
            }
            if try place(name, writtenAs: parts[1], checksum: parts[0]) { checksums[name] = parts[0] }
        }
        return ServedFiles(start: start, checksums: checksums)
    }

    func readStart() throws -> String {
        try text(at: Self.start)
    }

    func openEditorsPage() -> EditorsPage? {
        (try? text(at: Self.debugged)).flatMap { EditorsPage(described: $0, server: address) }
    }

    func stand(_ fetched: ServedFiles) throws {
        start = fetched.start
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.moveItem(at: being, to: folder)
        standing = fetched
    }

    func passOver(_ start: String) {
        self.start = start
    }

    func listen(startsAgain: @escaping () -> Void) {
        self.startsAgain = startsAgain
        guard let start, let changes = URL(string: Self.changes + start, relativeTo: address) else { return }
        events = DevServerEvents()
        let asked = listening.dataTask(with: changes)
        listeningTo = asked
        asked.resume()
    }

    private func makeListeningSession() -> URLSession {
        let patient = URLSessionConfiguration.ephemeral
        patient.timeoutIntervalForRequest = Self.secondsToListen
        patient.timeoutIntervalForResource = Self.secondsToListen
        return URLSession(configuration: patient, delegate: self, delegateQueue: .main)
    }

    private func place(_ name: String, writtenAs: String, checksum: String) throws -> Bool {
        let file = being.appendingPathComponent(name)
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let standing, standing.checksums[name] == checksum {
            try FileManager.default.copyItem(at: folder.appendingPathComponent(name), to: file)
            return true
        }
        guard let contents = try contents(at: writtenAs) else { return false }
        try contents.write(to: file)
        return true
    }

    private func text(at path: String) throws -> String {
        guard let contents = try contents(at: path) else { throw DevServerFailure.refused("there is no \(path)") }
        return String(decoding: contents, as: UTF8.self)
    }

    private func contents(at path: String) throws -> Data? {
        guard let url = URL(string: path, relativeTo: address) else {
            throw DevServerFailure.refused("\(path) is not an address")
        }
        let request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: Self.secondsToAnswer)
        let answered = DispatchSemaphore(value: 0)
        var outcome: Result<Data?, Error> = .success(nil)
        asking.dataTask(with: request) { data, response, error in
            let status = (response as? HTTPURLResponse)?.statusCode
            if let error {
                outcome = .failure(error)
            } else if status == 200 {
                outcome = .success(data ?? Data())
            } else if status != 404 {
                outcome = .failure(DevServerFailure.refused("\(path) was answered with \(status ?? 0)"))
            }
            answered.signal()
        }.resume()
        answered.wait()
        return try outcome.get()
    }
}

extension DevServer: URLSessionDataDelegate {
    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        guard dataTask === listeningTo else { return }
        for event in events.take(data) {
            switch event {
            case .startAgain: startsAgain()
            case .problem(let said): problem = said
            case .message, .begin: break
            }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard task === listeningTo, let error = error as? URLError, error.code != .cannotConnectToHost else { return }
        listen(startsAgain: startsAgain)
    }
}

enum DevServerEvent: Equatable {
    case startAgain
    case problem(String)
    case message(String)
    case begin
}

struct DevServerEvents {
    private static let end = Data("\n\n".utf8)
    private var heard = Data()

    mutating func take(_ data: Data) -> [DevServerEvent] {
        heard.append(data)
        var complete: [DevServerEvent] = []
        while let end = heard.range(of: Self.end) {
            let written = String(decoding: heard[heard.startIndex..<end.lowerBound], as: UTF8.self)
            heard.removeSubrange(heard.startIndex..<end.upperBound)
            if let event = Self.read(written) { complete.append(event) }
        }
        return complete
    }

    private static func read(_ written: String) -> DevServerEvent? {
        let lines = written.components(separatedBy: "\n")
        let said = lines.filter { $0.hasPrefix("data: ") }.map { $0.dropFirst("data: ".count) }
        switch lines.first {
        case "event: start-again": return .startAgain
        case "event: problem": return .problem(said.joined(separator: "\n"))
        case "event: begin": return .begin
        default: return said.isEmpty ? nil : .message(said.joined(separator: "\n"))
        }
    }
}

struct ReloadedByDevServer: ViewModifier {
    @ObservedObject var server: DevServer
    let app: CarriedApp
    let model: RuntimeModel

    private var lines: [String] { (server.problem ?? "").components(separatedBy: "\n") }

    private var isShown: Binding<Bool> {
        Binding { server.problem != nil } set: { shown in if !shown { server.problem = nil } }
    }

    func body(content: Content) -> some View {
        content
            .onAppear { server.listen(startsAgain: startAgain) }
            .alert(lines[0], isPresented: isShown) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(lines.dropFirst().joined(separator: "\n"))
            }
    }

    private func startAgain() {
        DispatchQueue.global(qos: .userInitiated).async {
            let asked = try? server.readStart()
            let fetching = Result { try server.fetch() }
            DispatchQueue.main.async {
                switch fetching {
                case .success(let fetched): run(fetched)
                case .failure(let refused): waitForNextChange(after: asked, refused)
                }
            }
        }
    }

    private func run(_ fetched: ServedFiles) {
        model.startAgain {
            defer { server.listen(startsAgain: startAgain) }
            server.problem = nil
            HostQuestions.shared.dismissAll()
            try server.stand(fetched)
            return try app.entrySource()
        }
    }

    private func waitForNextChange(after asked: String?, _ refused: Error) {
        server.say("the app was not started again: \(refused)\n")
        guard let asked else { return }
        server.passOver(asked)
        server.listen(startsAgain: startAgain)
    }
}

extension View {
    @ViewBuilder
    func reloaded(by server: DevServer?, app: CarriedApp, model: RuntimeModel) -> some View {
        if let server {
            modifier(ReloadedByDevServer(server: server, app: app, model: model))
        } else {
            self
        }
    }
}
#endif
