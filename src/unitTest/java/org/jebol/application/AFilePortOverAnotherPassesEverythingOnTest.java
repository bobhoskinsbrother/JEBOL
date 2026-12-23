package org.jebol.application;

import org.jebol.domain.host.FilePort;
import org.jebol.domain.host.WhatAFilePortLeavesToItsDefault;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AFilePortOverAnotherPassesEverythingOnTest {

    private static final String BESIDE = "http://127.0.0.1/app/words.txt";

    @ParameterizedTest
    @ValueSource(classes = {LayeredFiles.class, MountedFiles.class, FilesBesideUrlScript.class})
    @DisplayName("a file port that stands over another leaves nothing to the default, which would lose what the other does")
    void leavesNothingToTheDefault(Class<? extends FilePort> port) throws Exception {
        assertThat(WhatAFilePortLeavesToItsDefault.in(port)).isEmpty();
    }

    @Test
    @DisplayName("a url script's files are found through every port over them")
    void findsAUrlScriptsFiles() {
        MemoryFiles here = new MemoryFiles();
        here.makeDirectory("/work/", true);
        here.changeDirectory("/work/");
        FilePort files = new LayeredFiles(new MountedFiles(
                new FilesBesideUrlScript(here, new FilesBesideUrlScript.Place("http://127.0.0.1/app/main.reb", "/work/")),
                "/picked/", new MemoryFiles()), ListedFiles.of(List.of(), name -> new byte[0]));

        files.fetchThrough(url -> url.equals(BESIDE)
                ? Optional.of("words".getBytes(StandardCharsets.UTF_8)) : Optional.empty());

        assertThat(files.readBytes("words.txt")).asString(StandardCharsets.UTF_8).isEqualTo("words");
    }
}
