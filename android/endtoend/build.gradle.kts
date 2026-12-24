plugins {
    id("com.android.test")
}

android {
    namespace = "org.jebol.android.endtoend"
    compileSdk = 35
    targetProjectPath = ":app"

    experimentalProperties["android.experimental.self-instrumenting"] = true

    defaultConfig {
        minSdk = 33
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources.excludes += "META-INF/LICENSE*.md"
    }

    sourceSets["main"].java.srcDir("../stand-ins")
}

dependencies {
    implementation(platform("org.junit:junit-bom:5.11.4"))
    implementation("org.junit.jupiter:junit-jupiter-api")
    implementation("org.assertj:assertj-core:3.26.3")
    implementation("org.jebol:test-targets")
    implementation("androidx.test:runner:1.6.2")
    implementation("androidx.test.uiautomator:uiautomator:2.3.0")
    implementation("de.mannodermaus.junit5:android-test-core:2.0.2")
    runtimeOnly("de.mannodermaus.junit5:android-test-runner:2.0.2")
    runtimeOnly("org.junit.jupiter:junit-jupiter-engine")
}
