plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "easing"
    version = "1.0.0"
    jvmProvider = "dev.jebol.extension.easing.EasingExtension"
    webProvider = "dev.jebol.extension.easing.EasingExtension"
}
