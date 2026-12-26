plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "mathpresso"
    version = "0.1.0"
    jvmProvider = "dev.jebol.extension.mathpresso.MathPressoExtension"
    webProvider = "dev.jebol.extension.mathpresso.MathPressoExtension"
}
