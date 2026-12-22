plugins {
    id("jebol-optional")
}

dependencies {
    "functionalTestRuntimeOnly"(project(":optional:colors"))
}
