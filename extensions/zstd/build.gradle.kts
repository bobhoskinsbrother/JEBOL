plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "zstd"
    version = "0.1.0"
    jvmProvider = "dev.jebol.extension.zstd.ZstdExtension"
    webProvider = "dev.jebol.extension.zstd.ZstdExtension"
}
