import Foundation

enum CarriedExamples {
    static func requested(by arguments: [String]) -> String? {
        guard let flag = arguments.firstIndex(of: "--example"), flag + 1 < arguments.count else { return nil }
        return arguments[flag + 1]
    }

    static func unpack(_ name: String, from bundle: Bundle = .main) throws -> String {
        guard let carried = bundle.url(forResource: name, withExtension: nil),
              let root = NativeRuntime.filesRoot else {
            throw NativeRuntimeFailure.unavailable("The app carries no example called \(name).")
        }
        let folder = root.appendingPathComponent("examples", isDirectory: true)
        let unpacked = folder.appendingPathComponent(name, isDirectory: true)
        let files = FileManager.default
        try files.createDirectory(at: folder, withIntermediateDirectories: true)
        if files.fileExists(atPath: unpacked.path) { try files.removeItem(at: unpacked) }
        try files.copyItem(at: carried, to: unpacked)
        return "do %examples/\(name)/main.reb"
    }
}
