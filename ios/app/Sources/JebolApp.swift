import JebolRuntime
import SwiftUI

@main
struct JebolApp: App {
    init() {
        JebolRuntime.install()
    }

    var body: some Scene {
        JebolScene()
    }
}
