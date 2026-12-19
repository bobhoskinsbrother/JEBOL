import JebolRuntime
import SwiftUI

@main
struct App: SwiftUI.App {
    init() {
        JebolRuntime.install()
    }

    var body: some Scene {
        JebolScene()
    }
}
