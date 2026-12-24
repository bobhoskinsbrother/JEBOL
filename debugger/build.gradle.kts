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
}
