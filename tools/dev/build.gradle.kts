plugins {
    id("tools-java")
    id("tools-suites")
}

val tools = rootProject

dependencies {
    implementation(jebol("jebol-full"))
    implementation(jebol("jebol-debugger"))
    SUITE_SOURCE_SETS.forEach { suite ->
        add("${suite}Implementation", jebol("jebol-full"))
        add("${suite}Implementation", jebol("jebol-debugger"))
        add("${suite}Implementation", jebol("jebol-debugger-test-fixtures"))
        add("${suite}RuntimeOnly", jebol("jebol-desktop-test-fixtures"))
    }
    "endToEndTestImplementation"(jebol("jebol-web-test-fixtures"))
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(DESKTOP_JAVA)
}

val launcher = sourceSets.create("launcher")

dependencies {
    "launcherCompileOnly"(jebol("jebol-full"))
}

configurations.named(launcher.compileClasspathConfigurationName) {
    attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, DESKTOP_JAVA)
}

tasks.named<JavaCompile>(launcher.compileJavaTaskName) {
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

val debuggerJar = configurations.create("debuggerJar") { isTransitive = false }

dependencies {
    debuggerJar(jebol("jebol-debugger"))
}

val devJar = tasks.register<Jar>("devJar") {
    group = "build"
    description = "The dev tools, in a jar that starts with jebol-full.jar beside it"
    archiveBaseName = "jebol-dev"
    destinationDirectory = tools.layout.buildDirectory.dir("libs")
    from(launcher.output)
    from(sourceSets.main.get().output)
    from(contentsOf(debuggerJar)) {
        exclude("META-INF/MANIFEST.MF")
    }
    manifest {
        attributes(
            "Main-Class" to "dev.jebol.dev.DevLauncher",
            "Class-Path" to "jebol-full.jar jebol-full-${project.version}.jar jebol.jar",
            "Enable-Native-Access" to "ALL-UNNAMED",
            "Add-Exports" to "java.desktop/com.apple.eawt.event",
        )
    }
}

tasks.jar {
    archiveBaseName = "jebol-dev-classes"
}

fun Test.runsTheDevJar() {
    dependsOn(devJar, ":putJebolBesideTheTools", ":unpackWebBuild")
    val built = tools.layout.buildDirectory
    systemProperty("jebol.devJar", devJar.get().archiveFile.get().asFile.path)
    systemProperty("jebol.fullJar", built.file("libs/jebol-full-${project.version}.jar").get().asFile.path)
    systemProperty("jebol.webBuild", built.dir("jebol/web/full").get().asFile.path)
    systemProperty("jebol.webPage", built.file("jebol/web/runner.html").get().asFile.path)
}

val editors = tools.layout.projectDirectory.dir("editors")

tasks.withType<Test>().configureEach {
    inputs.dir(editors).withPropertyName("editors").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("jebol.editors", editors.asFile.path)
}

tasks.named<Test>("endToEndTests") {
    runsTheDevJar()
}

tasks.register<Test>("windowTests") {
    description = "The end-to-end tests that reload an app in its real window, in one fork that is not headless"
    runsTheTestsIn(sourceSets["endToEndTest"])
    opensRealWindows()
    runsTheDevJar()
}
