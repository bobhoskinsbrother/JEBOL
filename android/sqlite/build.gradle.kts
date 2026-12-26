plugins {
    id("com.android.library")
}

android {
    namespace = "dev.jebol.extension.sqlite.android"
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
    api("dev.jebol:sqlite:3.22.5") {
        exclude(group = "io.roastedroot")
        exclude(group = "run.endive")
    }
    compileOnly("dev.jebol:jebol:3.22.5")
}
