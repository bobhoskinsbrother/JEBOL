package org.jebol.devtools.llm;

import org.jebol.devtools.TheDevtoolsJar;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class WhatAnEndedProcessHeldCanBeDeletedAtOnceEndToEndTest {

    @TempDir
    Path scratch;

    @RepeatedTest(5)
    @DisplayName("a process that is closed has let go of its jar and its folder, so the next run can replace them")
    void letsGoOfItsFiles() throws Exception {
        TheDevtoolsJar devtools = TheDevtoolsJar.aloneIn(scratch.resolve("jar"));
        Path folder = Files.createDirectory(scratch.resolve("folder"));
        StartedProcess started = StartedProcess.from(
                new ProcessBuilder(devtools.commandFor("mcp")).directory(folder.toFile()));
        started.process().getOutputStream().write("""
                {"jsonrpc":"2.0","id":1,"method":"ping"}
                """.getBytes(StandardCharsets.UTF_8));
        started.process().getOutputStream().flush();
        assertThat(started.process().inputReader(StandardCharsets.UTF_8).readLine()).contains("result");

        started.close();

        Files.delete(scratch.resolve("jar/jebol-devtools.jar"));
        Files.delete(folder);
    }
}
