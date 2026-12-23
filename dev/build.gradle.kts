plugins {
    id("jebol-java")
    id("jebol-suites")
}

val core = rootProject
val desktop = project(":desktop")

dependencies {
    implementation(core)
    implementation(desktop)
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
    manifest {
        attributes(
            "Main-Class" to "org.jebol.dev.DevLauncher",
            "Class-Path" to "jebol-full.jar jebol-full-${project.version}.jar",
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
    dependsOn(devJar, ":desktop:fullJar")
    systemProperty("jebol.devJar", devJar.get().archiveFile.get().asFile.path)
}
