plugins {
    id("jebol-java")
    id("jebol-suites")
}

val core = rootProject
val desktop = project(":desktop")
val debugger = project(":debugger")

dependencies {
    implementation(core)
    implementation(desktop)
    implementation(debugger)
    listOf("unitTest", "functionalTest", "endToEndTest").forEach { suite ->
        add("${suite}Implementation", desktop)
        add("${suite}Implementation", debugger)
        add("${suite}Implementation", testFixtures(debugger))
    }
    "endToEndTestImplementation"(testFixtures(project(":web")))
    OPTIONAL_PARTS.forEach { "endToEndTestRuntimeOnly"(project(":optional:$it")) }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(DESKTOP_JAVA)
}

val launcher = sourceSets.create("launcher") {
    compileClasspath += files(desktop.layout.buildDirectory.dir("classes/java/launcher"))
}

tasks.named<JavaCompile>(launcher.compileJavaTaskName) {
    dependsOn(":desktop:compileLauncherJava")
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

val devJar = tasks.register<Jar>("devJar") {
    group = "build"
    description = "The dev tools, in a jar that starts with jebol-full.jar beside it"
    archiveBaseName = "jebol-dev"
    destinationDirectory = core.layout.buildDirectory.dir("libs")
    from(launcher.output)
    from(sourceSets.main.get().output)
    from(files(debugger.layout.buildDirectory.dir("classes/java/main")).builtBy(":debugger:classes"))
    manifest {
        attributes(
            "Main-Class" to "org.jebol.dev.DevLauncher",
            "Class-Path" to "jebol-full.jar jebol-full-${project.version}.jar jebol.jar",
            "Enable-Native-Access" to "ALL-UNNAMED",
            "Add-Exports" to "java.desktop/com.apple.eawt.event",
        )
    }
}

tasks.jar {
    archiveBaseName = "jebol-dev-classes"
    finalizedBy(devJar)
}

tasks.named<Test>("endToEndTests") {
    dependsOn(devJar, ":desktop:fullJar", ":web:buildWasmGC")
    systemProperty("jebol.devJar", devJar.get().archiveFile.get().asFile.path)
}

tasks.register<Test>("windowTests") {
    description = "The end-to-end tests that reload an app in its real window, in one fork that is not headless"
    runsTheTestsIn(sourceSets["endToEndTest"], "devWindowTests")
    useJUnitPlatform { includeTags(TESTS_THAT_OPEN_A_REAL_WINDOW) }
    systemProperty("java.awt.headless", "false")
    listOf("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY").forEach { name ->
        providers.environmentVariable(name).orNull?.let { environment(name, it) }
    }
    maxParallelForks = 1
    outputs.upToDateWhen { false }
    mustRunAfter("endToEndTests")
}

if (System.getProperty("os.name").startsWith("Mac")) {
    tasks.withType<Test>().configureEach {
        jvmArgs("--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED")
    }
}
