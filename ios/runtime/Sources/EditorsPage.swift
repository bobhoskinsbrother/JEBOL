#if targetEnvironment(simulator)
import Foundation

final class EditorsPage: NSObject {
    private static let letGo = Data(#"{"type":"request","seq":0,"command":"disconnect"}"#.utf8)
    private static let secondsToListen: TimeInterval = 7 * 24 * 60 * 60

    let folders: String
    private let address: URL
    private let posting = DispatchQueue(label: "jebol-to-editor")
    private let asking = URLSession(configuration: .ephemeral)
    private lazy var listening = makeListeningSession()
    private var events = DevServerEvents()
    private var give: (Data) -> Void = { _ in }
    private var hasBegun = false

    init?(described: String, server: URL) {
        let parts = described.split(separator: "\n", maxSplits: 1).map(String.init)
        guard parts.count == 2, let address = URL(string: "jebol-dev/editor?page=\(parts[0])", relativeTo: server) else {
            return nil
        }
        self.address = address
        folders = parts[1]
    }

    func begin(giving give: @escaping (Data) -> Void) {
        self.give = give
        listening.dataTask(with: address).resume()
    }

    func take(_ message: Data) {
        posting.async { self.post(message) }
    }

    func leave() {
        take(Data())
        posting.async { self.listening.invalidateAndCancel() }
    }

    private func makeListeningSession() -> URLSession {
        let patient = URLSessionConfiguration.ephemeral
        patient.timeoutIntervalForRequest = Self.secondsToListen
        patient.timeoutIntervalForResource = Self.secondsToListen
        return URLSession(configuration: patient, delegate: self, delegateQueue: nil)
    }

    private func post(_ message: Data) {
        var request = URLRequest(url: address)
        request.httpMethod = "POST"
        let answered = DispatchSemaphore(value: 0)
        asking.uploadTask(with: request, from: message) { _, _, _ in answered.signal() }.resume()
        answered.wait()
    }

    private func beginRun() {
        guard !hasBegun else { return }
        hasBegun = true
        give(Data())
    }
}

extension EditorsPage: URLSessionDataDelegate {
    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        for event in events.take(data) {
            switch event {
            case .message(let said): give(Data(said.utf8))
            case .begin: beginRun()
            default: break
            }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        give(Self.letGo)
        beginRun()
        session.finishTasksAndInvalidate()
    }
}
#endif
