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

dependencies {
    api(project(":host"))
    api("org.jebol:image-codecs:3.22.5")
    api("org.jebol:delect:3.22.5")
    api("org.jebol:view:3.22.5")
}
