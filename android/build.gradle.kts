import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.library") version "9.3.0" apply false
    id("com.android.application") version "9.3.0" apply false
    id("com.android.test") version "9.3.0" apply false
    id("de.mannodermaus.android-junit") version "2.0.2" apply false
}

val core = gradle.includedBuilds.single { it.name != "android" }
val coreForAndroid = core.task(":checkCoreForAndroid")
val emulatorScript = layout.projectDirectory.file("emulator.sh").asFile.path
val sdkDirFromLocalProperties = providers.fileContents(layout.projectDirectory.file("local.properties")).asText
    .map { text -> java.util.Properties().apply { load(text.reader()) }.getProperty("sdk.dir") ?: "" }
    .filter(String::isNotEmpty)
val defaultSdkForThisSystem = providers.systemProperty("user.home").map { home ->
    if (System.getProperty("os.name").startsWith("Mac")) "$home/Library/Android/sdk" else "$home/Android/Sdk"
}
val androidSdk = providers.environmentVariable("ANDROID_HOME")
    .orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
    .orElse(sdkDirFromLocalProperties)
    .orElse(defaultSdkForThisSystem)

val emulators = providers.gradleProperty("emulators").map(String::toInt).orElse(2)

val device = providers.gradleProperty("device")
val deviceSerials = device.map { it.split(",").map(String::trim).filter(String::isNotEmpty) }
    .orElse(emulators.map { count -> (0 until count).map { "emulator-${5584 - 2 * it}" } })
val isOnEmulators = !device.isPresent

val hostAddressesGiven = providers.gradleProperty("hostAddress")
    .map { given ->
        given.split(",").map(String::trim).filter(String::isNotEmpty)
            .associate { it.substringBefore("=") to it.substringAfter("=") }
    }
    .orElse(emptyMap())

val endToEndSerials = providers.gradleProperty("endToEndDevice")
    .map { it.split(",").map(String::trim).filter(String::isNotEmpty) }
    .orElse(deviceSerials.map { if (isOnEmulators) it.take(2) else it })

fun fingerprintsOf(serials: Provider<List<String>>) = serials.map { named ->
    if (isOnEmulators) {
        listOf()
    } else {
        named.map { serial ->
            val fingerprint = providers.exec {
                commandLine("${androidSdk.get()}/platform-tools/adb", "-s", serial,
                    "shell", "getprop", "ro.build.fingerprint")
                isIgnoreExitValue = true
            }.standardOutput.asText.get().trim()
            "$serial=$fingerprint"
        }
    }
}

val fingerprintsOfTheDevices = fingerprintsOf(deviceSerials)

val startEmulators = tasks.register<Exec>("startEmulators") {
    group = "verification"
    description = "Boot the API 35 tablet emulators the device suites run on, and wait until each has booted"
    onlyIf { isOnEmulators }
    environment("ANDROID_HOME", androidSdk.get())
    commandLine(emulatorScript, "start", emulators.get().toString())
}

val stopEmulators = tasks.register<Exec>("stopEmulators") {
    group = "verification"
    description = "Shut down the emulators the device suites ran on"
    onlyIf { isOnEmulators }
    environment("ANDROID_HOME", androidSdk.get())
    commandLine(emulatorScript, "stop", emulators.get().toString())
}

val deviceResults = layout.projectDirectory.dir("build/device-results")

val forgetLastDeviceResults = tasks.register<Delete>("forgetLastDeviceResults") {
    delete(deviceResults)
}
val runnerBuilder = "runnerBuilder" to "de.mannodermaus.junit5.AndroidJUnit5Builder"
val unitPackage = "dev.jebol.android.unit"
val endToEndPackage = "dev.jebol.android.endtoend"
val fixturesPackage = "dev.jebol.android.fixtures"

val namedClasses = providers.gradleProperty("classes").map { it.split(",").map(String::trim).filter(String::isNotEmpty) }
fun classesOf(isOwn: (String) -> Boolean) = namedClasses.map { named -> named.filter(isOwn) }
val isUnit = { name: String -> name.startsWith("$unitPackage.") }
val timingsPackage = "dev.jebol.android.timings"
val isEndToEnd = { name: String -> name.startsWith("$endToEndPackage.") || name.startsWith("$timingsPackage.") }
val unitClasses = classesOf(isUnit)
val functionalClasses = classesOf { !isUnit(it) && !isEndToEnd(it) }
val endToEndClasses = classesOf(isEndToEnd)

val requirementsMustBeMet = providers.gradleProperty("requirementsMustBeMet").orElse("false")

fun argumentsFor(classes: Provider<List<String>>, packageFilter: Pair<String, String>) =
    classes.map { named -> mapOf(runnerBuilder, "class" to named.joinToString(",")) }
        .orElse(mapOf(runnerBuilder, packageFilter))
        .zip(requirementsMustBeMet) { arguments, mustBeMet -> arguments + ("requirementsMustBeMet" to mustBeMet) }

fun isWanted(classes: Provider<List<String>>) = !namedClasses.isPresent || classes.get().isNotEmpty()

val theAppsApk = layout.projectDirectory.file("app/build/outputs/apk/debug/app-debug.apk")
val appTestApk = layout.projectDirectory.file("app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")

val androidUnitTests = tasks.register<DeviceShards>("androidUnitTests") {
    group = "verification"
    description = "Android's adapters on their own, with no interpreter, in shards across the devices"
    dependsOn(forgetLastDeviceResults, startEmulators, ":app:assembleDebug", ":app:assembleDebugAndroidTest")
    onlyIf { isWanted(unitClasses) }
    serials = deviceSerials
    deviceFingerprints = fingerprintsOfTheDevices
    outputs.cacheIf("it ran on phones, whose fingerprints are inputs") { !isOnEmulators }
    adb = androidSdk.map { "$it/platform-tools/adb" }
    appApk = theAppsApk
    testApk = appTestApk
    instrumentation = "dev.jebol.android.test/androidx.test.runner.AndroidJUnitRunner"
    runnerArguments = argumentsFor(unitClasses, "package" to unitPackage)
    results = deviceResults.dir("androidUnitTests")
    finalizedBy(stopEmulators, "archiveAndroidTestResults")
}

val androidFunctionalTests = tasks.register<DeviceShards>("androidFunctionalTests") {
    group = "verification"
    description = "An interpreter on ART running REBOL, Rebol's suite included, in shards across the devices"
    dependsOn(forgetLastDeviceResults, coreForAndroid, startEmulators, ":app:assembleDebug",
        ":app:assembleDebugAndroidTest")
    onlyIf { isWanted(functionalClasses) }
    serials = deviceSerials
    deviceFingerprints = fingerprintsOfTheDevices
    outputs.cacheIf("it ran on phones, whose fingerprints are inputs") { !isOnEmulators }
    adb = androidSdk.map { "$it/platform-tools/adb" }
    appApk = theAppsApk
    testApk = appTestApk
    instrumentation = "dev.jebol.android.test/androidx.test.runner.AndroidJUnitRunner"
    runnerArguments = argumentsFor(functionalClasses, "notPackage" to "$unitPackage,$fixturesPackage")
    results = deviceResults.dir("androidFunctionalTests")
    mustRunAfter(androidUnitTests)
    finalizedBy(stopEmulators, "archiveAndroidTestResults")
}

val testsOfPackagedApp = listOf(
    "AnAppOfOnesOwnEndToEndTest", "ACameraReachesTheExampleAppEndToEndTest", "ALocationReachesTheExampleAppEndToEndTest",
).map { "$endToEndPackage.$it" }

fun DeviceShards.drivesInstalledApps(suite: String) {
    group = "verification"
    dependsOn(forgetLastDeviceResults, startEmulators, ":app:assembleDebug", ":endtoend:assembleDebug")
    serials = endToEndSerials
    deviceFingerprints = fingerprintsOf(endToEndSerials)
    outputs.cacheIf("it ran on phones, whose fingerprints are inputs") { !isOnEmulators }
    adb = androidSdk.map { "$it/platform-tools/adb" }
    appApk = theAppsApk
    testApk = layout.projectDirectory.file("endtoend/build/outputs/apk/debug/endtoend-debug.apk")
    instrumentation = "dev.jebol.android.endtoend/androidx.test.runner.AndroidJUnitRunner"
    hostServerIdentity = layout.projectDirectory.dir("endtoend/host-server")
    hostServerKey = providers.gradleProperty("deviceHostKey")
        .orElse(providers.systemProperty("user.home").map { "$it/.config/jebol/device-host-key.pem" })
    hostAddresses = hostAddressesGiven
    hostSiteApp = layout.projectDirectory.dir("endtoend/host-site")
    webBuild = layout.projectDirectory.dir("../build/generated/teavm/wasm-gc")
    runnerPage = layout.projectDirectory.file("../web/site/runner.html")
    dependsOn(core.task(":web:buildWasmGC"))
    results = deviceResults.dir(suite)
    mustRunAfter(androidUnitTests, androidFunctionalTests)
    finalizedBy(stopEmulators, "archiveAndroidTestResults")
}

val androidEndToEndTests = tasks.register<DeviceShards>("androidEndToEndTests") {
    description = "The installed app driven from outside by UI Automator, its batches shared across the devices"
    drivesInstalledApps("androidEndToEndTests")
    onlyIf { isWanted(endToEndClasses) }
    runnerArguments = argumentsFor(endToEndClasses, "package" to endToEndPackage)
        .map { it + ("notClass" to testsOfPackagedApp.joinToString(",")) }
}

val packagedAppTests = tasks.register<DeviceShards>("packagedAppTests") {
    description = "An app made ready by the dev tools and named with -PpackagedApp=its.apk, driven from outside"
    drivesInstalledApps("packagedAppTests")
    otherApks.from(providers.gradleProperty("packagedApp"))
    runnerArguments = argumentsFor(provider { testsOfPackagedApp }, "package" to endToEndPackage)
    mustRunAfter(androidEndToEndTests)
}

stopEmulators { mustRunAfter(androidUnitTests, androidFunctionalTests, androidEndToEndTests, packagedAppTests) }

val archiveAndroidTestResults = tasks.register<Copy>("archiveAndroidTestResults") {
    group = "verification"
    description = "Copy the device suites' results into test-history/<timestamp>-android"
    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
    from(deviceResults) {
        include("*/*.xml")
    }
    into(layout.projectDirectory.dir("../test-history/$stamp-android"))
    mustRunAfter(androidUnitTests, androidFunctionalTests, androidEndToEndTests, packagedAppTests)
}

tasks.register("androidTests") {
    group = "verification"
    description = "The core's check against Android 13, then the unit, functional and end-to-end device suites, " +
        "then the archive"
    dependsOn(coreForAndroid, androidUnitTests, androidFunctionalTests, androidEndToEndTests)
    if (!namedClasses.isPresent) {
        dependsOn(":app:lintDebug", ":sqlite:lintDebug")
    }
}
