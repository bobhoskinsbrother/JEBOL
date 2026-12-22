plugins {
    java
    `java-test-fixtures`
}

val unitTest = sourceSets.create("unitTest")
val functionalTest = sourceSets.create("functionalTest")
val endToEndTest = sourceSets.create("endToEndTest")
val networkTest = sourceSets.create("networkTest")
val testSuites = listOf(unitTest, functionalTest, endToEndTest, networkTest)

val testLibraries = listOf(
    "org.junit.jupiter:junit-jupiter:5.11.4",
    "net.jqwik:jqwik:1.9.2",
    "org.assertj:assertj-core:3.26.3",
    "com.tngtech.archunit:archunit-junit5:1.4.1",
    "org.seleniumhq.selenium:selenium-java:4.27.0",
)

val core = rootProject

nameTestTarget()

dependencies {
    testLibraries.forEach { "testFixturesImplementation"(it) }
    if (project != core) {
        "testFixturesApi"(testFixtures(core))
    }
    testSuites.forEach { suite ->
        add(suite.implementationConfigurationName, testFixtures(project))
        testLibraries.forEach { add(suite.implementationConfigurationName, it) }
        add(suite.implementationConfigurationName, "org.junit.platform:junit-platform-launcher")
    }
}

testSuites.forEach { suite ->
    suite.compileClasspath += sourceSets.main.get().output
    suite.runtimeClasspath += sourceSets.main.get().output
    resolvesForDesktopJava(suite)
}

val unitTests = tasks.register<Test>("unitTests") {
    description = "Tests that never build an interpreter: values, codecs, the reader, the domain on its own"
    runsTheTestsIn(unitTest, suiteResultsName("unitTests"))
    maxHeapSize = "1g"
}

val functionalTests = tasks.register<Test>("functionalTests") {
    description = "Tests that build an interpreter and run REBOL through it"
    runsTheTestsIn(functionalTest, suiteResultsName("functionalTests"))
    useJUnitPlatform { excludeTags(TESTS_THAT_EXHAUST_THE_HEAP) }
    providers.systemProperty("parity.write").orNull?.let { systemProperty("parity.write", it) }
    mustRunAfter(unitTests)
}

tasks.register<Test>("endToEndTests") {
    description = "Tests that drive a real interface: the command line, a real browser, and local servers"
    runsTheTestsIn(endToEndTest, suiteResultsName("endToEndTests"),
        memoryEachForkNeeds = MEMORY_AN_END_TO_END_FORK_NEEDS, fewestForks = 2)
    providers.gradleProperty("endToEndForks").map(String::toInt).orNull?.let { maxParallelForks = it }
    systemProperty("junit.jupiter.testclass.order.default", "org.junit.jupiter.api.ClassOrderer\$OrderAnnotation")
    val built = core.layout.buildDirectory
    systemProperty("jebol.webBuild", built.dir("generated/teavm/wasm-gc").get().asFile.path)
    systemProperty("jebol.webSite", built.dir("site").get().asFile.path)
    systemProperty("jebol.installedLauncher", built.file("install/jebol/bin/jebol").get().asFile.path)
    systemProperty("jebol.coreJar", built.file("libs/jebol-core-3.22.5.jar").get().asFile.path)
    systemProperty("jebol.fullJar", built.file("libs/jebol-full-3.22.5.jar").get().asFile.path)
    useJUnitPlatform { excludeTags(TESTS_THAT_OPEN_A_REAL_WINDOW) }
    outputs.upToDateWhen { false }
    mustRunAfter(functionalTests)
}

tasks.register<Test>("networkTests") {
    description = "Rebol's own assertions that need the network, run against the hosts they name"
    runsTheTestsIn(networkTest, suiteResultsName("networkTests"))
    outputs.upToDateWhen { false }
    mustRunAfter(functionalTests)
}
