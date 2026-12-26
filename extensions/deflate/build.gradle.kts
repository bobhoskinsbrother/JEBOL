plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "deflate"
    version = "0.1.0"
    jvmProvider = "dev.jebol.extension.deflate.DeflateExtension"
    webProvider = "dev.jebol.extension.deflate.DeflateExtension"
}
