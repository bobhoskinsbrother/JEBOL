plugins {
    java
    `java-test-fixtures`
}

val suites = SUITE_SOURCE_SETS.map { sourceSets.create(it) }

dependencies {
    TEST_LIBRARIES.forEach { "testFixturesImplementation"(it) }
    "testFixturesApi"(jebol("jebol-test-fixtures"))
    "testFixturesApi"(jebol("jebol-test-targets"))
    suites.forEach { suite ->
        add(suite.implementationConfigurationName, testFixtures(project))
        TEST_LIBRARIES.forEach { add(suite.implementationConfigurationName, it) }
        add(suite.implementationConfigurationName, "org.junit.platform:junit-platform-launcher")
    }
}

suites.forEach { suite ->
    suite.compileClasspath += sourceSets.main.get().output
    suite.runtimeClasspath += sourceSets.main.get().output
    resolvesForDesktopJava(suite)
}

val unitTests = tasks.register<Test>("unitTests") {
    description = "Tests that start nothing"
    runsTheTestsIn(sourceSets["unitTest"])
    maxHeapSize = "1g"
}

val functionalTests = tasks.register<Test>("functionalTests") {
    description = "Tests that build an interpreter and run REBOL through it"
    runsTheTestsIn(sourceSets["functionalTest"])
    mustRunAfter(unitTests)
}

tasks.register<Test>("endToEndTests") {
    description = "Tests that drive the jars, a real browser and local servers"
    runsTheTestsIn(sourceSets["endToEndTest"], memoryEachForkNeeds = MEMORY_AN_END_TO_END_FORK_NEEDS, fewestForks = 2)
    systemProperty("junit.jupiter.testclass.order.default", "org.junit.jupiter.api.ClassOrderer\$OrderAnnotation")
    useJUnitPlatform { excludeTags(TESTS_THAT_OPEN_A_REAL_WINDOW) }
    outputs.upToDateWhen { false }
    mustRunAfter(functionalTests)
}
