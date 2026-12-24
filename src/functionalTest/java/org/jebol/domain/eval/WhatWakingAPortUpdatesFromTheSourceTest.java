package org.jebol.domain.eval;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WhatWakingAPortUpdatesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("WAKE-UP brings a port up to date before its AWAKE runs")
    @CsvSource(delimiter = '|', textBlock = """
            p: make port! [scheme: 'checksum method: 'md5] update p    | _
            p: open checksum://md5 write p "a" close p update p        | _
            p: open checksum://md5 write p "a" same? p update p        | #(true)
            p: open checksum://md5 write p "a" wake-up p make event! [type: 'read] p/data | #{0CC175B9C0F1B6A831C399E269772661}
            p: open checksum://md5 write p "a" seen: none p/awake: func [e] [seen: p/data true] wake-up p make event! [type: 'read] seen | #{0CC175B9C0F1B6A831C399E269772661}
            p: open checksum://md5 write p "a" p/awake: func [e] [false] wake-up p make event! [type: 'read] | #(false)
            p: make port! [scheme: 'clipboard] wake-up p make event! [type: 'read] | #(true)
            """)
    void updatesBeforeAsking(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "a port to {0}")
    @DisplayName("a file and a folder cannot be updated, so neither can be woken")
    @ValueSource(strings = {"%a", "%a/"})
    void refusesToWakeFiles(String opened, @TempDir Path root) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(root)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES));

        assertThat(Molder.moldAll(interpreter.run("""
                p: make port! %s
                e: try [wake-up p make event! [type: 'read]]
                reduce [e/id e/arg1]""".replace("%s", opened)).value())).isEqualTo("[no-port-action update:]");
    }
}
