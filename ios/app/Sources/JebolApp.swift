import SwiftUI

@main
struct JebolApp: App {
    @StateObject private var model = RuntimeModel()
    @Environment(\.scenePhase) private var scenePhase
    private let startsAutomatically = !ProcessInfo.processInfo.arguments.contains("--no-autorun")

    init() {
        PickedDocuments.shared.reopen()
        BackgroundWakes.shared.install()
        ScriptNotifications.shared.install()
        ScriptLocation.shared.install()
        ScriptCamera.shared.install()
        ScriptMidi.shared.install()
        HostQuestions.shared.install()
    }

    var body: some Scene {
        WindowGroup {
            VStack(spacing: 0) {
                controls.padding()
                Surface(drawing: model.drawing, wantsTyping: model.wantsTyping, measured: reportViewport,
                        report: { line in model.input(line) })
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .ignoresSafeArea(.container, edges: [.horizontal, .bottom])
            }
            .ignoresSafeArea(.keyboard)
            .onAppear {
                runRequestedExample()
                if startsAutomatically { model.activate() }
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .active: if startsAutomatically { model.activate() }
                case .background: model.background()
                default: break
                }
            }
        }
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

    private func runRequestedExample() {
        guard let name = CarriedExamples.requested(by: ProcessInfo.processInfo.arguments) else { return }
        do {
            model.source = try CarriedExamples.unpack(name)
        } catch {
            model.source = "do make error! {\(error.localizedDescription)}"
        }
    }

    private func reportViewport(_ size: CGSize) {
        NativeRuntime.shared.reportViewport(width: Int(size.width.rounded()), height: Int(size.height.rounded()))
    }
}
