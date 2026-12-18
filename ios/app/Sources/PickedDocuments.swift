import Foundation
import UIKit
import UniformTypeIdentifiers

final class PickedDocuments {
    static let mountFolder = "/picked/"
    static let shared = PickedDocuments(
        table: NativeRuntime.filesRoot.map { $0.deletingLastPathComponent().appendingPathComponent($0.lastPathComponent + "-picks") },
        bookmarks: UserDefaults.standard)

    private static let bookmarksKey = "jebol.picked.bookmarks"

    struct Pick: Equatable {
        let number: Int
        let name: String
        let url: URL
        let isFolder: Bool

        var path: String { PickedDocuments.mountFolder + "\(number)/" + name + (isFolder ? "/" : "") }
    }

    private let table: URL?
    private let bookmarks: UserDefaults
    private(set) var picks: [Int: Pick] = [:]

    init(table: URL?, bookmarks: UserDefaults) {
        self.table = table
        self.bookmarks = bookmarks
    }

    func reopen() {
        var stored = bookmarks.dictionary(forKey: Self.bookmarksKey) as? [String: Data] ?? [:]
        picks = [:]
        for (number, bookmark) in stored {
            var stale = false
            guard let number = Int(number),
                  let url = try? URL(resolvingBookmarkData: bookmark, bookmarkDataIsStale: &stale) else {
                stored.removeValue(forKey: number)
                continue
            }
            _ = url.startAccessingSecurityScopedResource()
            if stale, let fresh = try? url.bookmarkData() { stored[String(number)] = fresh }
            picks[number] = Pick(number: number, name: url.lastPathComponent, url: url, isFolder: url.hasDirectoryPath)
        }
        bookmarks.set(stored, forKey: Self.bookmarksKey)
        writeTable()
    }

    func keep(_ url: URL, isFolder: Bool) -> Pick {
        _ = url.startAccessingSecurityScopedResource()
        let number = (picks.keys.max() ?? 0) + 1
        let pick = Pick(number: number, name: url.lastPathComponent, url: url, isFolder: isFolder)
        picks[number] = pick
        if let bookmark = try? url.bookmarkData() {
            var stored = bookmarks.dictionary(forKey: Self.bookmarksKey) as? [String: Data] ?? [:]
            stored[String(number)] = bookmark
            bookmarks.set(stored, forKey: Self.bookmarksKey)
        }
        writeTable()
        return pick
    }

    static func contentTypes(from filterPairs: [String]) -> [UTType] {
        let patterns = stride(from: 1, to: filterPairs.count, by: 2)
            .flatMap { filterPairs[$0].split(separator: ";").map { $0.trimmingCharacters(in: .whitespaces) } }
        if patterns.isEmpty || patterns.contains(where: { $0 == "*" || $0 == "*.*" }) { return [.item] }
        let types = patterns.compactMap { pattern -> UTType? in
            guard pattern.hasPrefix("*.") else { return nil }
            return UTType(filenameExtension: String(pattern.dropFirst(2)))
        }
        return types.isEmpty ? [.item] : types
    }

    private func writeTable() {
        guard let table else { return }
        let lines = picks.values.sorted { $0.number < $1.number }.map { pick in
            [String(pick.number), pick.name, pick.url.path, pick.isFolder ? "folder" : "file"].joined(separator: "\t")
        }
        try? (lines.map { $0 + "\n" }.joined()).write(to: table, atomically: true, encoding: .utf8)
    }
}
