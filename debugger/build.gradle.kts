plugins {
    id("jebol-java")
    id("jebol-suites")
}

dependencies {
    implementation(rootProject)
    "testFixturesImplementation"(rootProject)
    listOf("unitTest", "functionalTest").forEach { suite ->
        add("${suite}Implementation", rootProject)
        add(sourceSets[suite].runtimeOnlyConfigurationName, testFixtures(project(":desktop")))
    }
}

tasks.jar {
    archiveBaseName = "jebol-debugger"
    holdsLicences()
}

tasks.register<Jar>("functionalTestJar") {
    group = "build"
    description = "The debugger's functional tests and their fixtures as a jar, for android/ to run on ART"
    archiveFileName = "jebol-debugger-functional-tests.jar"
    from(sourceSets["functionalTest"].output)
    from(sourceSets["testFixtures"].output)
}
