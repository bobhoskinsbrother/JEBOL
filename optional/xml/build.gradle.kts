plugins {
    id("jebol-optional")
}

dependencies {
    "runtimeOnly"(project(":optional:html-entities"))
    "functionalTestRuntimeOnly"(project(":optional:html-entities"))
}
