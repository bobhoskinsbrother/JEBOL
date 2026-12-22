plugins {
    id("jebol-optional")
}

dependencies {
    "functionalTestRuntimeOnly"(project(":optional:colors"))
    "functionalTestRuntimeOnly"(project(":optional:image-codecs"))
}
