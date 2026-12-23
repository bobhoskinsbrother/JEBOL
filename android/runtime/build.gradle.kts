plugins {
    id("com.android.library")
}

android {
    namespace = "org.jebol.android.runtime"
    compileSdk = 35

    defaultConfig {
        minSdk = 33
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

@Suppress("UNCHECKED_CAST")
val optionalParts = (gradle as ExtensionAware).extra["optionalParts"] as List<String>

dependencies {
    api(project(":host"))
    optionalParts.forEach { api("org.jebol.optional:$it:3.22.5") }
}
