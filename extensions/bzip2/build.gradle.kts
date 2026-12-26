plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "bzip2"
    version = "1.1.0"
    jvmProvider = "dev.jebol.extension.bzip2.Bzip2Extension"
    webProvider = "dev.jebol.extension.bzip2.Bzip2Extension"
}
