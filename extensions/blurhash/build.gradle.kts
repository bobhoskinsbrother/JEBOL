plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "blurhash"
    version = "1.0.0"
    jvmProvider = "dev.jebol.extension.blurhash.BlurHashExtension"
    webProvider = "dev.jebol.extension.blurhash.BlurHashExtension"
}
