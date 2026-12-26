package dev.jebol.suite;

import dev.jebol.application.Interpreter;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SuiteHostTest {

    private static String answerTo(String source) {
        Interpreter interpreter = SuiteHost.anInterpreterFor(
                SuiteHost.grantEverything());
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readTheErrorIdFrom(String source) {
        return answerTo("failure: try [" + source + "] "
                + "either error? failure [failure/id] ['no-error]");
    }

    @Test
    @DisplayName("the environment can be read, rather than refused")
    void readsTheEnvironment() {
        assertThat(readTheErrorIdFrom("get-env \"PATH\""))
                .as("a suite file reads PWD and HOME; answering 'no environment' "
                        + "makes a stop the gate never sees")
                .isEqualTo("no-error");
    }

    @Test
    @DisplayName("and listed")
    void listsTheEnvironment() {
        assertThat(readTheErrorIdFrom("list-env")).isEqualTo("no-error");
    }

    @Test
    @DisplayName("a process can be started, rather than refused")
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
            because = "it starts a program, and an Android app runs none: CALL refuses as a page's does")
    void aprocessCanBeStarted() {
        assertThat(readTheErrorIdFrom("call/shell/wait \"exit 0\""))
                .as("evaluation-test and module-test shell out; 'no way to start "
                        + "a program' was this tool's answer, never the gate's")
                .isEqualTo("no-error");
    }

    @Test
    @DisplayName("the suite's own data files are where the suite looks for them")
    void thedataFilesAreThere() {
        assertThat(answerTo("exists? %units/files/quit.r3"))
                .isEqualTo("file");
    }

    @Test
    @DisplayName("the home folder is the run's own, so no file is left in the user's or read from it")
    void homeIsTheRunsOwnFolder() {
        assertThat(answerTo("system/options/home = first split-path system/options/data"))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("and a script can be run from one, which needs all of it at once")
    void ascriptRunsFromAdataFile() {
        assertThat(answerTo("42 = do %units/files/quit-return.r3"))
                .isEqualTo("#(true)");
    }
}
