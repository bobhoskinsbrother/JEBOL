plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "jebol"

val androidSdk: File? = run {
    val localProperties = file("android/local.properties")
    val sdkDirFromLocalProperties = if (localProperties.isFile) {
        java.util.Properties().apply { localProperties.reader().use(::load) }.getProperty("sdk.dir")
    } else {
        null
    }
    val home = System.getProperty("user.home")
    listOfNotNull(
        System.getenv("ANDROID_HOME"),
        System.getenv("ANDROID_SDK_ROOT"),
        sdkDirFromLocalProperties,
        "$home/Android/Sdk",
        "$home/Library/Android/sdk",
    ).map(::File).firstOrNull { it.resolve("platforms").isDirectory }
}

if (androidSdk != null) {
    val localProperties = file("android/local.properties")
    if (!localProperties.exists()) {
        localProperties.writeText("sdk.dir=" + androidSdk.absolutePath.replace("\\", "\\\\") + "\n")
    }
    includeBuild("android")
}

val onAMacWithXcode = System.getProperty("os.name").lowercase().startsWith("mac")
        && File("/Applications/Xcode.app").isDirectory
if (onAMacWithXcode) {
    val asked = providers.exec {
        commandLine("bash", settingsDir.resolve("ios/can-build-for-ios.sh").path)
        isIgnoreExitValue = true
    }
    if (asked.result.get().exitValue == 0) {
        includeBuild("ios")
    } else {
        logger.lifecycle("iOS is left out: this Xcode has no iOS platform to build for. Xcode > Settings > Components installs it.")
    }
}

include("desktop", "web", "debugger", "test-targets", "publishing", "publishing:central")

include("extensions:sqlite", "extensions:postgres", "extensions:vault")

include("optional:lzw", "optional:crush", "optional:lzav", "optional:lz4", "optional:lzma", "optional:brotli",
    "optional:mysql", "optional:daytime", "optional:csv", "optional:xml", "optional:html-entities", "optional:plist",
    "optional:bbcode", "optional:wav", "optional:ico", "optional:swf", "optional:pdf", "optional:whois",
    "optional:colors", "optional:prebol", "optional:form-oid", "optional:png-filter",
    "optional:image-natives", "optional:image-codecs", "optional:checksums", "optional:bases",
    "optional:ciphers", "optional:curves", "optional:delect", "optional:midi", "optional:view",
    "optional:product")

include(
    "extensions:easing", "extensions:blurhash", "extensions:mathpresso", "extensions:deflate",
    "extensions:zlib-ng", "extensions:zstd", "extensions:bzip2", "extensions:brotli", "extensions:blend2d",
)
