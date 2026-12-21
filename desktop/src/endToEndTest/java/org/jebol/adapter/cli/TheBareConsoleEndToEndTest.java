package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheBareConsoleEndToEndTest {

    private record Session(int exitStatus, String printed, String reported) {
    }

    private static Session openASessionIn(Path directory, String typed) {
        return openASessionIn(directory, typed, new String[0]);
    }

    private static Session openASessionIn(Path directory, String typed, String... switches) {
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        ByteArrayOutputStream reported = new ByteArrayOutputStream();
        int status = Repl.runCommandLine(switches,
                new ByteArrayInputStream(typed.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(printed, true, StandardCharsets.UTF_8),
                new PrintStream(reported, true, StandardCharsets.UTF_8),
                directory.toString());
        return new Session(status, printed.toString(StandardCharsets.UTF_8),
                reported.toString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("start runs, so the REBOL banner prints and the console's own does not")
    void startRunsAndTheBannerPrints(@TempDir Path directory) {
        Session session = openASessionIn(directory, """
                system/options/boot-level
                quit
                """);

        assertThat(session.printed())
                .as("the banner start builds")
                .contains("╔")
                .contains("Apache 2.0 License, see LICENSE.")
                .as("start ran to its end, which is where boot-level becomes full")
                .contains("== full")
                .as("and the console's own banner is gone")
                .doesNotContain("JEBOL -- REBOL 3 on the JVM");
        assertThat(session.reported()).isEmpty();
        assertThat(session.exitStatus()).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {42, -1})
    @DisplayName("quit/return at the prompt sets the process exit status")
    void leavesWithWhatQuitCarried(int status, @TempDir Path directory) {
        Session session = openASessionIn(directory, """
                quit/return %d
                print "still running"
                """.formatted(status), "-q");

        assertThat(session.exitStatus()).isEqualTo(status);
        assertThat(session.printed()).isEqualTo(">> ");
        assertThat(session.reported()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-v", "-V", "-qv"})
    @DisplayName("the version switch prints the same identification as VERSION and exits without opening the prompt")
    void printsVersionAndExits(String option, @TempDir Path directory) {
        Session session = openASessionIn(directory, """
                quit/return 42
                """, option);

        assertThat(session.exitStatus()).isZero();
        assertThat(session.printed())
                .isEqualTo(openASessionIn(directory, "", "--do", "print version").printed())
                .startsWith("REBOL/core 3.22.5 (JEBOL port)\nBuild:        java-21 (javac-21, ")
                .endsWith("""
                         UTC)
                        Copyright (c) 2012 REBOL Technologies
                        Copyright (c) 2012-2026 Rebol Open Source Contributors
                        Source:       https://github.com/bobhoskinsbrother/JEBOL
                        """);
        assertThat(session.reported()).isEmpty();
    }

    @Test
    @DisplayName("-v exits before --do runs or an app folder needs an entry point")
    void showsVersionBeforeLookingForScript(@TempDir Path directory) {
        Session session = openASessionIn(directory, "", "-v", "--do", "quit/return 73", directory.toString());

        assertThat(session.exitStatus()).isZero();
        assertThat(session.printed()).isEqualTo(openASessionIn(directory, "", "-v").printed());
        assertThat(session.reported()).isEmpty();
    }

    @Test
    @DisplayName("start reads the fifteen VERSION/DATA fields back in their original order and types")
    void startKeepsTheBuildFields(@TempDir Path directory) {
        Session session = openASessionIn(directory, "", "--do", """
                b: system/build
                print (load/as version/data 'unbound) = reduce [
                    'Rebol system/product system/version system/platform b/os b/arch b/vendor b/sys b/abi
                    b/compiler b/target b/date b/git b/libc b/os-version
                ]
                print [b/compiler b/target date? b/date any [string? b/git b/git = 'none]]
                """);

        assertThat(session.exitStatus()).isZero();
        assertThat(session.reported()).isEmpty();
        assertThat(session.printed()).isEqualTo("""
                true
                javac-21 java-21 true true
                """);
    }

    @Test
    @DisplayName("the banner names the JEBOL port rather than Rebol's own branch")
    void namesTheJebolPortInTheBanner(@TempDir Path directory) {
        Session session = openASessionIn(directory, """
                quit
                """);

        assertThat(session.printed())
                .contains("REBOL/core 3.22.5 (JEBOL port)")
                .contains("2012 REBOL Technologies", "2012-2026 Rebol Open Source Contributors")
                .contains("https://github.com/bobhoskinsbrother/JEBOL")
                .doesNotContain("https://github.com/Oldes/Rebol3")
                .doesNotContain("Oldes branch");
    }

    @Test
    @DisplayName("every service is granted, and a file where it started asks first, which no one can answer, as in r3")
    void grantsEveryServiceButAFileThatAsks(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("data.txt"), "found it");

        Session session = openASessionIn(directory, """
                read/string %data.txt
                not error? try [get-env "HOME"]
                quit
                """);

        assertThat(session.printed())
                .contains("** Access error: security violation: %"
                        + directory.resolve("data.txt").toRealPath())
                .contains("== #(true)");
    }

    @Test
    @DisplayName("with -s the machine is in reach, as it is for a script")
    void reachesTheMachineWithSecurityOff(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("data.txt"), "found it");

        Session session = openASessionIn(directory, """
                read/string %data.txt
                not error? try [get-env "HOME"]
                quit
                """, "-s");

        assertThat(session.printed())
                .contains("== \"found it\"")
                .contains("== #(true)");
    }

    @Test
    @DisplayName("and the session reads, evaluates and reports as any console does")
    void stillReadsEvaluatesAndReports(@TempDir Path directory) {
        Session session = openASessionIn(directory, """
                1 + 2
                divide 1 0
                2 + 2
                quit
                """);

        assertThat(session.printed())
                .contains("== 3")
                .contains("** Math error: attempt to divide by zero")
                .contains("== 4");
    }
}
