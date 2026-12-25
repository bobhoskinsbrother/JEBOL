plugins {
    id("jebol-java")
    id("jebol-suites")
}

val core = rootProject
val desktop = project(":desktop")
val devtools = project(":devtools")

dependencies {
    implementation(devtools)
    implementation(core)
    "testFixturesImplementation"(desktop)
    listOf("functionalTest", "endToEndTest").forEach { suite ->
        add("${suite}Implementation", desktop)
        add("${suite}RuntimeOnly", testFixtures(desktop))
        OPTIONAL_PARTS.forEach { add("${suite}RuntimeOnly", project(":optional:$it")) }
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(DESKTOP_JAVA)
}

val appFolder = layout.projectDirectory.dir("app")
val carriedApp = layout.buildDirectory.dir("generated/carried-app")

val listCarriedApp = tasks.register<Sync>("listCarriedApp") {
    description = "The app's files as the companion jar carries them, with the list of their names"
    from(appFolder) {
        exclude("build/**", "linux/**", "macos/**", "windows/**", ".gitignore")
    }
    into(carriedApp.map { it.dir("org/jebol/devtools/app/carried") })
    doLast {
        val names = destinationDir.walkTopDown().filter { it.isFile && it.name != "files.txt" }
            .map { it.relativeTo(destinationDir).invariantSeparatorsPath }.sorted().toList()
        destinationDir.resolve("files.txt").writeText(names.joinToString("\n", postfix = "\n"))
    }
}

sourceSets.main {
    resources.srcDir(listCarriedApp.map { carriedApp.get() })
}

val desktopsLauncher = files(desktop.layout.buildDirectory.dir("classes/java/launcher"))
    .builtBy(":desktop:compileLauncherJava")
val launcher = sourceSets.create("launcher") {
    compileClasspath += desktopsLauncher
}
tasks.named<JavaCompile>(launcher.compileJavaTaskName) {
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

val devtoolsAppJar = tasks.register<Jar>("devtoolsAppJar") {
    group = "build"
    description = "The dev tools' window, in a jar that starts with jebol-devtools.jar beside it"
    archiveBaseName = "jebol-devtools-app"
    destinationDirectory = core.layout.buildDirectory.dir("libs")
    from(launcher.output)
    from(sourceSets.main.get().output)
    manifest {
        attributes(
            "Main-Class" to "org.jebol.devtools.app.DevtoolsAppLauncher",
            "Class-Path" to "jebol-devtools.jar jebol-devtools-${project.version}.jar",
        )
    }
}

tasks.jar {
    archiveBaseName = "jebol-devtools-app-classes"
}

val devtoolsJarFile = core.layout.buildDirectory.file("libs/jebol-devtools-${project.version}.jar")

val installableFolder = tasks.register<Sync>("installableFolder") {
    description = "The app's folder with the dev tools' jar in it, to be packaged"
    dependsOn(":devtools:devtoolsJar")
    from(appFolder) {
        exclude("build/**")
    }
    from(devtoolsJarFile) {
        into("tools")
        rename { "jebol-devtools.jar" }
    }
    into(layout.buildDirectory.dir("installable"))
    preserve {
        include("build/**")
    }
}

val packageDevtoolsApp = tasks.register<JavaExec>("packageDevtoolsApp") {
    group = "build"
    description = "The dev tools' window as an app to install on this system, made by the dev tools themselves"
    dependsOn(installableFolder)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA) }
    classpath = files(devtoolsJarFile)
    mainClass = "org.jebol.devtools.DevtoolsLauncher"
    args("package", "--desktop", layout.buildDirectory.dir("installable").get().asFile.path)
}

tasks.withType<Test>().configureEach {
    inputs.dir(appFolder).withPropertyName("app").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("jebol.devtoolsApp", appFolder.asFile.path)
}

fun Test.runsTheJars() {
    dependsOn(devtoolsAppJar, ":devtools:devtoolsJar")
    systemProperty("jebol.devtoolsJar", devtoolsJarFile.get().asFile.path)
    systemProperty("jebol.devtoolsAppJar", devtoolsAppJar.get().archiveFile.get().asFile.path)
}

tasks.named<Test>("endToEndTests") {
    runsTheJars()
}

tasks.register<Test>("windowTests") {
    description = "The end-to-end test that opens the companion jar's real window, in one fork that is not headless"
    runsTheTestsIn(sourceSets["endToEndTest"], suiteResultsName("windowTests"))
    useJUnitPlatform { includeTags(TESTS_THAT_OPEN_A_REAL_WINDOW) }
    systemProperty("java.awt.headless", "false")
    listOf("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR").forEach { name ->
        providers.environmentVariable(name).orNull?.let { environment(name, it) }
    }
    runsTheJars()
    if (providers.systemProperty("os.name").get() == "Linux") {
        dependsOn(packageDevtoolsApp)
        systemProperty("jebol.devtoolsPackages", layout.buildDirectory.dir("installable/build/jebol/linux/package").get().asFile.path)
    }
    maxParallelForks = 1
    outputs.upToDateWhen { false }
    mustRunAfter("endToEndTests")
}
