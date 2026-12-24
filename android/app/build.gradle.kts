plugins {
    id("com.android.application")
    id("de.mannodermaus.android-junit")
}

android {
    namespace = "org.jebol.android"
    compileSdk = 35

    packaging {
        resources.merges += "jebol-fixtures.txt"
    }

    lint {
        checkDependencies = true
        checkTestSources = true
    }

    defaultConfig {
        applicationId = "org.jebol.android"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "3.22.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    sourceSets["androidTest"].java.srcDir("../stand-ins")
}

abstract class BundleTheApp : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val appDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val resources: DirectoryProperty

    @TaskAction
    fun bundle() {
        val into = resources.get().asFile.resolve("jebol-app")
        into.deleteRecursively()
        into.mkdirs()
        val app = appDirectory.get().asFile
        val names = app.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(app).invariantSeparatorsPath }
            .sorted()
            .toList()
        names.forEach { name -> app.resolve(name).copyTo(into.resolve(name), overwrite = true) }
        val quote = "\""
        fun quoted(text: String) = quote + text.replace("\\", "\\\\").replace(quote, "\\" + quote) + quote
        into.resolve("app.json").writeText(
            "{" + quoted("files") + ":" + names.joinToString(",", "[", "]", transform = ::quoted) +
                "," + quoted("entry") + ":" + quoted("main.reb") + "}")
    }
}

val bundleTheApp = tasks.register<BundleTheApp>("bundleTheApp") {
    appDirectory = rootProject.layout.projectDirectory.dir("../examples/r3-gui")
    resources = layout.buildDirectory.dir("generated/jebol-app")
}

androidComponents {
    onVariants { variant ->
        variant.sources.resources?.addGeneratedSourceDirectory(bundleTheApp, BundleTheApp::resources)
    }
}

val core = gradle.includedBuilds.single { it.name != "android" }
val coreFunctionalTests = files(core.projectDir.resolve("build/libs/jebol-interpreter-3.22.5-functional-tests.jar")) {
    builtBy(core.task(":functionalTestJar"))
}
val debuggerFunctionalTests = files(core.projectDir.resolve("debugger/build/libs/jebol-debugger-functional-tests.jar")) {
    builtBy(core.task(":debugger:functionalTestJar"))
}
val sqliteFunctionalTests = files(core.projectDir.resolve("extensions/sqlite/build/libs/jebol-sqlite-3.22.5-functional-tests.jar")) {
    builtBy(core.task(":extensions:sqlite:functionalTestJar"))
}
@Suppress("UNCHECKED_CAST")
val optionalParts = (gradle as ExtensionAware).extra["optionalParts"] as List<String>
val optionalPartsFunctionalTests = optionalParts.map { name ->
    files(core.projectDir.resolve("optional/$name/build/libs/jebol-optional-$name-functional-tests.jar")) {
        builtBy(core.task(":optional:$name:functionalTestJar"))
    }
}

dependencies {
    implementation(project(":runtime"))
    debugImplementation(project(":debugging"))
    androidTestImplementation(project(":debugging"))
    androidTestImplementation(project(":sqlite"))
    androidTestImplementation(coreFunctionalTests)
    androidTestImplementation(debuggerFunctionalTests)
    androidTestImplementation(sqliteFunctionalTests)
    optionalPartsFunctionalTests.forEach { androidTestImplementation(it) }
    androidTestCompileOnly("net.jqwik:jqwik-api:1.9.2")
    androidTestImplementation(testFixtures("org.jebol:jebol:3.22.5"))
    androidTestImplementation(platform("org.junit:junit-bom:5.11.4"))
    androidTestImplementation("org.junit.jupiter:junit-jupiter-api")
    androidTestImplementation("org.junit.jupiter:junit-jupiter-params")
    androidTestImplementation("org.assertj:assertj-core:3.26.3")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

configurations.configureEach {
    if (name.endsWith("AndroidTestRuntimeClasspath")) {
        exclude(group = "net.jqwik")
    }
}
