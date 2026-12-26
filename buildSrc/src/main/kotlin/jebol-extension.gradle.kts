import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    java
    `java-test-fixtures`
}

val declaration = extensions.create<JebolExtensionDeclaration>("jebolExtension")

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror", "-proc:none"))
}

group = "dev.jebol"
version = "3.22.5"

val jvmLibraries: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

configurations.named("implementation") {
    extendsFrom(jvmLibraries)
}

val core = project(":")

nameTestTarget()

dependencies {
    "compileOnly"(core)
}

val writeExtensionDescriptor = tasks.register<WriteExtensionDescriptor>("writeExtensionDescriptor") {
    group = "build"
    description = "Write META-INF/jebol/extension.reb from the extension's declaration"
    extensionName = declaration.name
    extensionVersion = declaration.version
    jvmProvider = declaration.jvmProvider
    webProvider = declaration.webProvider
    androidProvider = declaration.androidProvider
    jvmLibraries.from(configurations.named("jvmLibraries"))
    webAssets.from(declaration.webAssets)
    val resourcesDirectory = layout.projectDirectory.dir("src/main/resources")
    resources.from(resourcesDirectory)
    resourcesRoot = resourcesDirectory.asFile.path
    destination = layout.buildDirectory.dir("generated/jebol-extension")
}

dependencies {
    "compileOnly"("org.teavm:teavm-jso:0.16.0")
    "compileOnly"("org.teavm:teavm-jso-apis:0.16.0")
    "compileOnly"("org.jetbrains:annotations:24.1.0")
}

sourceSets.main {
    resources.srcDir(writeExtensionDescriptor)
}

val pinnedLibraries = layout.projectDirectory.file("libraries.sha256")

val verifyLibraries = tasks.register<VerifyLibraries>("verifyLibraries") {
    group = "verification"
    description = "Check the library jars that ship with the extension against the digests in libraries.sha256"
    libraries.from(jvmLibraries.incoming.artifactView {
        componentFilter { it is ModuleComponentIdentifier }
    }.files)
    pinned.from(pinnedLibraries)
    verified = layout.buildDirectory.file("verified-libraries.txt")
}

tasks.jar {
    dependsOn(verifyLibraries)
    archiveFileName = declaration.name.map { "jebol-$it.jar" }
    from(declaration.webAssets) {
        into("META-INF/jebol/assets")
    }
    val libraries: FileCollection = jvmLibraries
    inputs.files(libraries).withPropertyName("jvmLibraries").withPathSensitivity(PathSensitivity.NAME_ONLY)
    doFirst {
        manifest.attributes["Class-Path"] = libraries.files.map { it.name }.sorted().joinToString(" ")
    }
}

val assembleExtension = tasks.register<Sync>("assembleExtension") {
    group = "build"
    description = "Put the extension's jar and the library jars its manifest names in one folder"
    from(tasks.jar)
    from(jvmLibraries)
    into(layout.buildDirectory.dir("jebol-extension"))
}

val testLibraries = listOf(
    "org.junit.jupiter:junit-jupiter:5.11.4",
    "org.assertj:assertj-core:3.26.3",
)

writesItsFixtureIndex()

val unitTest = sourceSets.create("unitTest")
val functionalTest = sourceSets.create("functionalTest")
val endToEndTest = sourceSets.create("endToEndTest")

dependencies {
    "testFixturesImplementation"(core)
    "testFixturesImplementation"(testFixtures(core))
    testLibraries.forEach { "testFixturesImplementation"(it) }
}

val testFixturesOutput = sourceSets["testFixtures"].output

listOf(unitTest, functionalTest, endToEndTest).forEach { suite ->
    suite.compileClasspath += sourceSets.main.get().output + testFixturesOutput
    suite.runtimeClasspath += sourceSets.main.get().output + testFixturesOutput
    resolvesForDesktopJava(suite)
    dependencies {
        add(suite.implementationConfigurationName, core)
        add(suite.implementationConfigurationName, testFixtures(core))
        add(suite.implementationConfigurationName, "net.jqwik:jqwik:1.9.2")
        add(suite.runtimeOnlyConfigurationName, testFixtures(project(":desktop")))
        testLibraries.forEach { add(suite.implementationConfigurationName, it) }
        add(suite.runtimeOnlyConfigurationName, "org.junit.platform:junit-platform-launcher")
    }
    configurations.named(suite.implementationConfigurationName) {
        extendsFrom(jvmLibraries)
    }
}

val gateResults = core.layout.buildDirectory.dir("test-results")

fun Test.runsTheTestsIn(suite: SourceSet, resultsName: Provider<String>) {
    group = "verification"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA) }
    testClassesDirs = suite.output.classesDirs
    classpath = suite.runtimeClasspath
    useJUnitPlatform()
    jvmArgs("-Xss2m")
    takesForksFromMemoryLeft()
    keepsTemporaryFilesOnDisk()
    findsBrowserDriversWithoutWaitingForTheNetwork()
    systemProperty("java.awt.headless", "true")
    val jqwikDatabase = layout.buildDirectory.file("jqwik-database")
    jvmArgumentProviders.add(PlacesOnThisMachine(jqwikDatabase.map { listOf("-Djqwik.database=${it.asFile.path}") }))
    inputs.file(core.layout.projectDirectory.file("README.md"))
        .withPropertyName("readme")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    reports.junitXml.outputLocation = resultsName.flatMap { gateResults.map { results -> results.dir(it) } }
    testLogging {
        events("failed")
        showStackTraces = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.register<Test>("unitTests") {
    description = "The extension's tests that never build an interpreter"
    runsTheTestsIn(unitTest, declaration.name.map { "${it}UnitTests" })
    maxParallelForks = Runtime.getRuntime().availableProcessors()
}

tasks.register<Test>("functionalTests") {
    description = "The extension's tests that build an interpreter and run REBOL through it"
    runsTheTestsIn(functionalTest, declaration.name.map { "${it}FunctionalTests" })
    maxParallelForks = Runtime.getRuntime().availableProcessors()
}

dependencies {
    add(endToEndTest.implementationConfigurationName, testFixtures(project(":web")))
    add(endToEndTest.implementationConfigurationName, SELENIUM)
}

tasks.register<Test>("endToEndTests") {
    description = "The extension's tests that run jebol-full and a built site, with and without it"
    runsTheTestsIn(endToEndTest, declaration.name.map { "${it}EndToEndTests" })
    dependsOn(assembleExtension, ":desktop:fullJar", ":web:assembleWebBuildWithExtensions", ":web:buildWasmGC")
    workingDir = core.layout.projectDirectory.asFile
    val folder = layout.buildDirectory.dir("jebol-extension")
    val extensionJar = declaration.name.flatMap { name -> folder.map { it.file("jebol-$name.jar") } }
    val fullJar = core.layout.buildDirectory.file("libs/jebol-full-3.22.5.jar")
    val webBuildWith = core.layout.buildDirectory.dir("generated/web-with-extensions")
    val webBuildWithout = core.layout.buildDirectory.dir("generated/teavm/wasm-gc")
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "-Djebol.extensionFolder=" + folder.get().asFile.path,
            "-Djebol.extensionJar=" + extensionJar.get().asFile.path,
            "-Djebol.fullJar=" + fullJar.get().asFile.path,
            "-Djebol.webBuildWithExtensions=" + webBuildWith.get().asFile.path,
            "-Djebol.webBuild=" + webBuildWithout.get().asFile.path,
        )
    })
    systemProperty("junit.jupiter.testclass.order.default", "org.junit.jupiter.api.ClassOrderer\$OrderAnnotation")
    outputs.upToDateWhen { false }
}
