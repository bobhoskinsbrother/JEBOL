plugins {
    id("jebol-optional")
}

dependencies {
    "runtimeOnly"(project(":optional:image-codecs"))
    "functionalTestRuntimeOnly"(project(":optional:image-codecs"))
}
