package dev.jebol.devtools;

import dev.jebol.application.PackagedApp;
import dev.jebol.devtools.llm.AiSettings;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class WhatSaysHowToPackageIsNotTheAppsTest {

    @ParameterizedTest
    @EnumSource(Platform.class)
    @DisplayName("no platform's generated project is a file of the app's")
    void leavesOutEachProject(Platform platform) {
        assertThat(PackagedApp.carries(platform.folder() + "/one.txt")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {AppReb.FILE, SigningKey.FILE, IosSigning.FILE})
    @DisplayName("neither is a file the build tools read")
    void leavesOutWhatTheToolsRead(String name) {
        assertThat(PackagedApp.carries(name)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"jebol-devtools.jar", "jebol-devtools-3.22.5.jar"})
    @DisplayName("nor are the build tools themselves, where someone keeps them in the app's folder")
    void leavesOutTheTools(String name) {
        assertThat(PackagedApp.carries(name)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {AiSettings.FILE, ".mcp.json"})
    @DisplayName("nor is what connects an LLM and says what it may do")
    void leavesOutWhatIsForAnLlm(String name) {
        assertThat(PackagedApp.carries(name)).isFalse();
    }
}
