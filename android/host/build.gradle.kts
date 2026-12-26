plugins {
    id("com.android.library")
}

android {
    namespace = "dev.jebol.adapter.android"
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
    api("dev.jebol:jebol:3.22.5")
    implementation("dev.jebol.optional:image-codecs:3.22.5")
}
