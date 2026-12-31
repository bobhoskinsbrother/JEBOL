package dev.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class APackageCarriesTheAppsOwnFilesTest {

    @ParameterizedTest
    @ValueSource(strings = {"main.reb", "lib/part.reb", "pictures/a dot.png", "web.reb", "webs/one.txt",
            "notes/build/plan.txt", "lib/app.reb", "lib/web/files/one.txt", "lib/environment.txt", "keys.txt",
            "a.jks.txt", ".well-known/one.json", "tests.reb", "lib/tests/one.reb"})
    @DisplayName("a file of the app's is carried, wherever it is in its folder")
    void carriesTheApps(String name) {
        assertThat(PackagedApp.carries(name)).isTrue();
        assertThat(PackagedApp.isSecret(name)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"app.reb", "build/jebol/web/site/main.reb", "build.gradle.kts", "settings.gradle", "gradlew",
            "gradle/wrapper/gradle-wrapper.jar", ".git/config", ".gradle/one", "local.properties",
            "android-signing.properties", "ios-signing.properties", "apt-signing.properties", "web/index.html", "web/files/main.reb",
            "android/files/main.reb", "ios/Info.plist", "linux/one", "macos/one", "windows/one", "tests/notes.reb"})
    @DisplayName("what says how to package it, what was made from it and its tests are not")
    void leavesOutTheBuild(String name) {
        assertThat(PackagedApp.carries(name)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"upload.jks", "keys/App.KEYSTORE", "keys/app.p12", "app.pfx", "AuthKey.p8",
            "one.mobileprovision", ".env", "lib/.env", ".env.local", "lib/.ENV"})
    @DisplayName("a signing key and a file of passwords are not, whatever folder they are in")
    void leavesOutSecrets(String name) {
        assertThat(PackagedApp.carries(name)).isFalse();
        assertThat(PackagedApp.isSecret(name)).isTrue();
    }
}
