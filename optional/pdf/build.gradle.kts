plugins {
    id("jebol-optional")
}

dependencies {
    "runtimeOnly"(project(":optional:png-filter"))
    "functionalTestRuntimeOnly"(project(":optional:png-filter"))
}
