import SwiftUI

@main
struct JebolApp: App {
    @StateObject private var model = RuntimeModel()
    @Environment(\.scenePhase) private var scenePhase
    private let startsAutomatically = !ProcessInfo.processInfo.arguments.contains("--no-autorun")

    var body: some Scene {
        WindowGroup {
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
            }
            .padding()
            .background(GeometryReader { view in
                Color.clear
                    .onAppear { reportViewport(view.size) }
                    .onChange(of: view.size) { _, size in reportViewport(size) }
            })
            .onAppear { if startsAutomatically { model.activate() } }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .active: if startsAutomatically { model.activate() }
                case .background: model.background()
                default: break
                }
            }
        }
    }

    private func reportViewport(_ size: CGSize) {
        NativeRuntime.shared.reportViewport(width: Int(size.width.rounded()), height: Int(size.height.rounded()))
    }
}
