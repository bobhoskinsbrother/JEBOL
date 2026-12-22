plugins {
    id("jebol-optional")
}

group = "org.jebol"
version = "3.22.5"

dependencies {
    listOf("unitTest", "functionalTest", "endToEndTest").forEach { suite ->
        add(sourceSets[suite].runtimeOnlyConfigurationName, project(":optional:delect"))
        add(sourceSets[suite].runtimeOnlyConfigurationName, project(":optional:image-codecs"))
    }
}

tasks.register<Jar>("functionalTestJar") {
    group = "build"
    description = "The tests of the window functions and the GUI as a jar, for android/ to run on ART"
    archiveBaseName = "jebol-view"
    archiveClassifier = "functional-tests"
    from(sourceSets["functionalTest"].output)
    from("src/testFixtures/resources")
}
