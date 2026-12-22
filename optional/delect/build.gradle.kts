plugins {
    id("jebol-optional")
}

group = "org.jebol"
version = "3.22.5"

tasks.register<Jar>("functionalTestJar") {
    group = "build"
    description = "The tests of DELECT and of the GUI that needs it as a jar, for android/ to run on ART"
    archiveBaseName = "jebol-delect"
    archiveClassifier = "functional-tests"
    from(sourceSets["functionalTest"].output)
}
