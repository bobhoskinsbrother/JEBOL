plugins {
    id("com.android.library")
}

android {
    namespace = "org.jebol.android.debugging"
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
    implementation(project(":runtime"))
    implementation("org.jebol:debugger:3.22.5")
}
