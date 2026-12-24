import OSLog
import SwiftUI

public enum JebolRuntime {
    public static func install() {
        PickedDocuments.shared.reopen()
        BackgroundWakes.shared.install()
        ScriptNotifications.shared.install()
        ScriptLocation.shared.install()
        ScriptCamera.shared.install()
        ScriptMidi.shared.install()
        HostQuestions.shared.install()
    }
}

public struct JebolScene: Scene {
    @StateObject private var model = RuntimeModel()

    public init() {}

    public var body: some Scene {
        WindowGroup {
            if let app = CarriedApp.toRun {
                #if targetEnvironment(simulator)
                PackagedScreen(app: app, model: model).reloaded(by: DevServer.shared, app: app, model: model)
                #else
                PackagedScreen(app: app, model: model)
                #endif
            } else {
                DeveloperScreen(model: model)
            }
        }
    }
}

struct CarriedApp: Decodable, Equatable {
    static let folderName = "jebol-app"

    let entry: String
    let colour: String?
    let look: String?
    var folder: URL = URL(fileURLWithPath: "/")

    private enum CodingKeys: String, CodingKey { case entry, colour, look }

    static let inBundle: CarriedApp? = read(from: .main)

    static let toRun: CarriedApp? = {
        #if targetEnvironment(simulator)
        if let inBundle, let server = DevServer.shared { return server.serve(inBundle) ?? inBundle }
        #endif
        return inBundle
    }()

    static func read(from bundle: Bundle) -> CarriedApp? {
        guard let folder = bundle.url(forResource: folderName, withExtension: nil) else { return nil }
        return read(folder: folder)
    }

    static func read(folder: URL) -> CarriedApp? {
        guard let described = try? Data(contentsOf: folder.appendingPathComponent("app.json")),
              var app = try? JSONDecoder().decode(CarriedApp.self, from: described) else { return nil }
        app.folder = folder
        return app
    }

    func entrySource() throws -> String {
        try String(contentsOf: folder.appendingPathComponent(entry), encoding: .utf8)
    }
}

struct ResumePoint: Codable {
    let source: String
    let place: String
}

enum ResumeFile {
    static let location = NativeRuntime.filesRoot.map {
        $0.deletingLastPathComponent().appendingPathComponent($0.lastPathComponent + "-resume.json")
    }

    static func save(_ point: ResumePoint) {
        guard let location, let encoded = try? JSONEncoder().encode(point) else { return }
        try? encoded.write(to: location, options: .atomic)
    }

    static func read() -> ResumePoint? {
        guard let location, let encoded = try? Data(contentsOf: location) else { return nil }
        return try? JSONDecoder().decode(ResumePoint.self, from: encoded)
    }

    static var isIgnoredForThisLaunch: Bool {
        UserDefaults.standard.bool(forKey: "ApplePersistenceIgnoreState")
    }
}

struct PackagedScreen: View {
    let app: CarriedApp
    @ObservedObject var model: RuntimeModel
    @Environment(\.scenePhase) private var scenePhase
    private static let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JEBOL", category: "app")

    var body: some View {
        Surface(drawing: model.drawing, wantsTyping: model.wantsTyping, measured: reportViewport,
                report: { line in model.input(line) })
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .ignoresSafeArea(.container, edges: [.horizontal, .bottom])
            .ignoresSafeArea(.keyboard)
            .onAppear {
                loadEntry()
                model.activate()
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .active: model.activate()
                case .background: model.background()
                default: break
                }
            }
            .onChange(of: model.place) { _, place in
                ResumeFile.save(ResumePoint(source: model.appSource, place: place))
            }
            .onChange(of: model.status) { _, status in
                Self.log.notice("\(status, privacy: .public)")
            }
    }

    private func loadEntry() {
        do {
            model.source = try app.entrySource()
        } catch {
            model.source = "do make error! {\(error.localizedDescription)}"
        }
        if app == .inBundle, !ResumeFile.isIgnoredForThisLaunch, let point = ResumeFile.read(), point.source == model.source {
            model.resumePlace = point.place
        }
    }

    private func reportViewport(_ size: CGSize) {
        NativeRuntime.shared.reportViewport(width: Int(size.width.rounded()), height: Int(size.height.rounded()))
    }
}

struct DeveloperScreen: View {
    @ObservedObject var model: RuntimeModel
    @Environment(\.scenePhase) private var scenePhase
    private let startsAutomatically = !ProcessInfo.processInfo.arguments.contains("--no-autorun")

    var body: some View {
        VStack(spacing: 0) {
            controls.padding()
            Surface(drawing: model.drawing, wantsTyping: model.wantsTyping, measured: reportViewport,
                    report: { line in model.input(line) })
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .ignoresSafeArea(.container, edges: [.horizontal, .bottom])
        }
        .ignoresSafeArea(.keyboard)
        .onAppear {
            if !runRequestedExample() { restoreSavedScript() }
            if startsAutomatically { model.activate() }
        }
        .onChange(of: scenePhase) { _, phase in
            switch phase {
            case .active: if startsAutomatically { model.activate() }
            case .background: model.background()
            default: break
            }
        }
        .onChange(of: model.appSource) { _, source in ResumeFile.save(ResumePoint(source: source, place: model.place)) }
        .onChange(of: model.place) { _, place in ResumeFile.save(ResumePoint(source: model.appSource, place: place)) }
    }

    private var controls: some View {
        VStack(alignment: .leading, spacing: 20) {
            Text("JEBOL").font(.title)
            HStack {
                TextField("REBOL source", text: $model.source)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .textFieldStyle(.roundedBorder)
                    .accessibilityIdentifier("source")
                Button { model.source = "" } label: { Image(systemName: "xmark.circle") }
                    .accessibilityLabel("Clear source")
                    .accessibilityIdentifier("clearSource")
            }
            HStack {
                Button("Run", action: model.foreground)
                    .buttonStyle(.borderedProminent)
                    .accessibilityIdentifier("run")
                Button("Stop", action: model.stop)
                    .buttonStyle(.bordered)
                    .disabled(!model.isRunning)
                    .accessibilityIdentifier("stop")
            }
            Text(model.result)
                .font(.largeTitle.monospaced())
                .accessibilityIdentifier("result")
            Text(model.status)
                .font(.caption)
                .accessibilityIdentifier("status")
            ScrollView {
                Text(model.output)
                    .font(.body.monospaced())
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityIdentifier("output")
            }
            .frame(maxHeight: 120)
        }
    }

    private func restoreSavedScript() {
        guard !ResumeFile.isIgnoredForThisLaunch, let point = ResumeFile.read(), !point.source.isEmpty else { return }
        model.source = point.source
        model.resumePlace = point.place
    }

    private func runRequestedExample() -> Bool {
        guard let name = CarriedExamples.requested(by: ProcessInfo.processInfo.arguments) else { return false }
        do {
            model.source = try CarriedExamples.unpack(name)
        } catch {
            model.source = "do make error! {\(error.localizedDescription)}"
        }
        return true
    }

    private func reportViewport(_ size: CGSize) {
        NativeRuntime.shared.reportViewport(width: Int(size.width.rounded()), height: Int(size.height.rounded()))
    }
}
