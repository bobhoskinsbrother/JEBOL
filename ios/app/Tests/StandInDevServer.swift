import Foundation
import Network

final class StandInDevServer {
    private static let changes = "jebol-dev/changes?start="
    private static let streamed = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n: listening\n\n"

    private let listener: NWListener
    private let serving = DispatchQueue(label: "stand-in-dev-server")
    private var answers: [String: Data] = [:]
    private var asked: [String] = []
    private var start = ""
    private var problems: [String] = []
    private var listening: [NWConnection] = []

    init() throws {
        let local = NWParameters.tcp
        local.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .any)
        listener = try NWListener(using: local)
    }

    func begin() -> Int {
        let ready = DispatchSemaphore(value: 0)
        listener.stateUpdateHandler = { state in if state == .ready { ready.signal() } }
        listener.newConnectionHandler = { [weak self] connection in self?.answer(connection) }
        listener.start(queue: serving)
        ready.wait()
        return Int(listener.port!.rawValue)
    }

    func end() {
        serving.sync {
            listener.cancel()
            listening.forEach { $0.cancel() }
            listening = []
        }
    }

    func give(start: String, list: String, files: [String: String]) {
        serving.sync {
            answers = files.mapValues { Data($0.utf8) }
            answers["jebol-dev/start"] = Data(start.utf8)
            answers["jebol-dev/files"] = Data(list.utf8)
            asked = []
            problems = []
            self.start = start
            listening.forEach(tellToStartAgain)
            listening = []
        }
    }

    func showProblem(_ problem: String) {
        serving.sync {
            problems.append(problem)
            listening.forEach { tell($0, of: problem) }
        }
    }

    func filesAsked() -> [String] {
        serving.sync { asked.filter { !$0.hasPrefix("jebol-dev/") } }
    }

    private func answer(_ connection: NWConnection) {
        connection.start(queue: serving)
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { request, _, _, _ in
            let words = String(decoding: request ?? Data(), as: UTF8.self).split(separator: " ")
            let path = words.count > 1 ? String(words[1].dropFirst()) : ""
            if path.hasPrefix(Self.changes) {
                self.listen(connection, since: String(path.dropFirst(Self.changes.count)))
            } else {
                self.give(path, to: connection)
            }
        }
    }

    private func give(_ path: String, to connection: NWConnection) {
        asked.append(path)
        let contents = answers[path]
        let status = contents == nil ? "404 Not Found" : "200 OK"
        let head = "HTTP/1.1 \(status)\r\nContent-Length: \(contents?.count ?? 0)\r\nConnection: close\r\n\r\n"
        connection.send(content: Data(head.utf8) + (contents ?? Data()),
                        completion: .contentProcessed { _ in connection.cancel() })
    }

    private func listen(_ connection: NWConnection, since known: String) {
        connection.send(content: Data(Self.streamed.utf8), completion: .contentProcessed { _ in })
        guard known == start else { return tellToStartAgain(connection) }
        problems.forEach { tell(connection, of: $0) }
        listening.append(connection)
    }

    private func tell(_ connection: NWConnection, of problem: String) {
        let lines = problem.components(separatedBy: "\n").map { "data: \($0)\n" }.joined()
        connection.send(content: Data("event: problem\n\(lines)\n".utf8), completion: .contentProcessed { _ in })
    }

    private func tellToStartAgain(_ connection: NWConnection) {
        connection.send(content: Data("event: start-again\ndata: changed\n\n".utf8), contentContext: .finalMessage,
                        completion: .contentProcessed { _ in connection.cancel() })
    }
}
