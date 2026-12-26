plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "blend2d"
    version = "0.12.0"
    jvmProvider = "dev.jebol.extension.blend2d.Blend2DExtension"
    webProvider = "dev.jebol.extension.blend2d.Blend2DExtension"
}

dependencies {
    jvmLibraries(project(":optional:image-codecs"))
}
