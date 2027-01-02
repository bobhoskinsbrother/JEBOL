plugins {
    id("tools-java")
    id("tools-suites")
}

val tools = rootProject

evaluationDependsOn(":devtools")

val releasePrograms = project(":devtools").extensions.getByType<SourceSetContainer>()["release"].runtimeClasspath

dependencies {
    implementation(project(":devtools"))
    "endToEndTestImplementation"(testFixtures(project(":devtools")))
    "endToEndTestRuntimeOnly"(releasePrograms)
    "endToEndTestImplementation"(jebol("jebol-debugger"))
    "endToEndTestImplementation"(jebol("jebol-web-test-fixtures"))
    implementation(jebol("jebol-interpreter"))
    "testFixturesImplementation"(jebol("jebol-full"))
    listOf("functionalTest", "endToEndTest").forEach { suite ->
        add("${suite}Implementation", jebol("jebol-full"))
        add("${suite}RuntimeOnly", jebol("jebol-desktop-test-fixtures"))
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
    val carried = "dev/jebol/devtools/app/carried"
    from(appFolder) {
        exclude("build/**", "linux/**", "macos/**", "windows/**", ".gitignore")
        into(carried)
    }
    into(carriedApp)
    doLast {
        val folder = destinationDir.resolve(carried)
        val names = folder.walkTopDown().filter { it.isFile && it.name != "files.txt" }
            .map { it.relativeTo(folder).invariantSeparatorsPath }.sorted().toList()
        folder.resolve("files.txt").writeText(names.joinToString("\n", postfix = "\n"))
    }
}

sourceSets.main {
    resources.srcDir(listCarriedApp.map { carriedApp.get() })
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

val devtoolsAppJar = tasks.register<Jar>("devtoolsAppJar") {
    group = "build"
    description = "The dev tools' window, in a jar that starts with jebol-devtools.jar beside it"
    archiveBaseName = "jebol-devtools-app"
    destinationDirectory = tools.layout.buildDirectory.dir("libs")
    from(launcher.output)
    from(sourceSets.main.get().output)
    manifest {
        attributes(
            "Main-Class" to "dev.jebol.devtools.app.DevtoolsAppLauncher",
            "Class-Path" to "jebol-devtools.jar jebol-devtools-${project.version}.jar",
        )
    }
}

tasks.jar {
    archiveBaseName = "jebol-devtools-app-classes"
}

val devtoolsJarFile = tools.layout.buildDirectory.file("libs/jebol-devtools-${project.version}.jar")

val installableFolder = tasks.register<Sync>("installableFolder") {
    description = "The app's folder with the dev tools' jar in it, to be packaged"
    val releasedJar = providers.gradleProperty("releasedJar")
    if (!releasedJar.isPresent) {
        dependsOn(":devtools:devtoolsJar")
    }
    from(appFolder) {
        exclude("build/**")
    }
    from(releasedJar.map<Any> { file(it) }.orElse(devtoolsJarFile)) {
        into("tools")
        rename { "jebol-devtools.jar" }
    }
    into(layout.buildDirectory.dir("installable"))
    preserve {
        include("build/**")
    }
}

fun packagesOfThisSystem(): File {
    val system = providers.systemProperty("os.name").get().lowercase()
    val made = if (system.startsWith("windows")) "windows" else if (system.startsWith("mac")) "macos" else "linux"
    return layout.buildDirectory.dir("installable/build/jebol/$made/package").get().asFile
}

val releaseJavaProgram: Provider<String> = providers.gradleProperty("releaseJava")
    .zip(providers.systemProperty("os.name")) { java, system ->
        if (system.startsWith("Windows")) "$java/bin/java.exe" else "$java/bin/java"
    }
    .orElse(javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA) }
        .map { it.executablePath.asFile.path })

fun JavaExec.runsOnReleaseJava() {
    executable(releaseJavaProgram.get())
}

val packageDevtoolsApp = tasks.register<JavaExec>("packageDevtoolsApp") {
    group = "build"
    description = "The dev tools' window as an app to install on this system, with the Java its commands use"
    dependsOn(installableFolder)
    runsOnReleaseJava()
    classpath = releasePrograms
    mainClass = "dev.jebol.devtools.DevtoolsPackages"
    args(installableFolder.get().destinationDir.path)
}

tasks.register<JavaExec>("releaseDevtoolsApp") {
    group = "publishing"
    description = "The dev tools' app for this system as it is given out, and its checksum. -PreleasedJar names the jar it carries"
    dependsOn(packageDevtoolsApp)
    runsOnReleaseJava()
    classpath = releasePrograms
    mainClass = "dev.jebol.devtools.DevtoolsDownloads"
    args(packagesOfThisSystem().path,
        tools.layout.buildDirectory.dir("release").get().asFile.path)
}

val browserApp = tasks.register<Sync>("prepareBrowserWorkbench") {
    from(appFolder) {
        exclude("main.reb", "browser.reb", "build/**", "linux/**", "macos/**", "windows/**", ".gitignore")
    }
    from(appFolder.file("browser.reb")) {
        rename { "main.reb" }
    }
    into(layout.buildDirectory.dir("browser-workbench"))
    preserve {
        include("build/**", "web/**")
    }
}

tasks.register<JavaExec>("packageBrowserWorkbench") {
    group = "build"
    description = "Package the workbench as a site that connects directly to a dev tools service"
    dependsOn(browserApp, ":devtools:devtoolsJar")
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(DESKTOP_JAVA) }
    classpath = files(devtoolsJarFile)
    mainClass = "dev.jebol.devtools.DevtoolsLauncher"
    args("package", "--web", browserApp.get().destinationDir.absolutePath)
}

tasks.withType<Test>().configureEach {
    inputs.dir(appFolder).withPropertyName("app").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("jebol.devtoolsApp", appFolder.asFile.path)
    systemProperty("jebol.release", JEBOL_RELEASE)
}

fun Test.runsTheJars() {
    dependsOn(devtoolsAppJar, ":devtools:devtoolsJar")
    systemProperty("jebol.devtoolsJar", devtoolsJarFile.get().asFile.path)
    systemProperty("jebol.devtoolsAppJar", devtoolsAppJar.get().archiveFile.get().asFile.path)
}

tasks.named<Test>("endToEndTests") {
    runsTheJars()
    dependsOn(":installDist", browserApp)
    systemProperty("jebol.installedTools", tools.layout.buildDirectory.dir("install/jebol-tools").get().asFile.path)
    systemProperty("jebol.browserWorkbench", browserApp.get().destinationDir.path)
}

tasks.register<Test>("windowTests") {
    description = "The end-to-end test that opens the companion jar's real window, in one fork that is not headless"
    runsTheTestsIn(sourceSets["endToEndTest"])
    opensRealWindows()
    runsTheJars()
    dependsOn(packageDevtoolsApp)
    systemProperty("jebol.devtoolsPackages", packagesOfThisSystem().path)
    systemProperty("jebol.releaseJava", releaseJavaProgram.get())
}
