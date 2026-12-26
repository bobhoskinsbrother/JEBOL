package dev.jebol.application;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.adapter.host.JavaProcess;
import dev.jebol.adapter.host.ProcessEnvironment;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;

class AnArgumentReachesTheChildWholeTest {

    private static final Duration A_CHILD_JVM_STARTING_ON_A_BUSY_MACHINE = Duration.ofSeconds(30);

    @TempDir
    Path folder;

    private String answerTo(Path root, String source) {
        Bounds bounds = Bounds.standard().withTimeLimit(A_CHILD_JVM_STARTING_ON_A_BUSY_MACHINE);
        for (HostService service : HostService.values()) {
            bounds = bounds.grant(service);
        }
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(FileSystemPort.rootFileSystem(root))
                        .withEnvironment(new ProcessEnvironment())
                        .withProcesses(new JavaProcess()),
                OutputPort.discard(),
                bounds);
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("CALL of a block hands over each string as one argument, whatever a shell would make of it")
    void callsWithEachArgumentWhole() {
        assertThat(answerTo(folder, """
                write %child.r3 {REBOL [] write %heard.txt mold system/options/args}
                given: reduce [
                    {a&echo x>%made.txt} {b" "c} {d e\\} {%PATH%} {^^"&echo y>made.txt} {$(touch made.txt)} {it's}]
                call/wait join reduce [to-local-file system/options/boot "child.r3"] given
                heard: to string! read %heard.txt
                either heard = mold/flat given ['whole] [heard]""")).isEqualTo("whole");
        assertThat(folder.resolve("made.txt")).doesNotExist();
    }

    @Test
    @DisplayName("LAUNCH/WITH hands over each argument molded and whole, a backslash before its closing quote included")
    void launchesWithEachArgumentWhole() {
        assertThat(answerTo(folder, """
                write %child.r3 {REBOL [] write %heard.txt mold system/options/args}
                given: ["a&echo x>made.txt" "C:\\dir\\" "%PATH%" 42]
                launch/with/wait %child.r3 given
                wanted: map-each one given [mold/flat one]
                heard: to string! read %heard.txt
                either heard = mold wanted ['whole] [heard]""")).isEqualTo("whole");
        assertThat(folder.resolve("made.txt")).doesNotExist();
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows allows no quote in a folder's name")
    @DisplayName("a folder whose name holds shell code is only a name to the program LAUNCH starts")
    void runsNothingFromFolderName() throws IOException {
        Path hostile = Files.createDirectory(folder.resolve("it's \"$(touch made.txt)`touch made.txt`"));

        assertThat(answerTo(hostile, """
                write %child.r3 {REBOL [] write %heard.txt {here}}
                launch/wait %child.r3
                to string! read %heard.txt""")).contains("here");
        assertThat(hostile.resolve("made.txt")).doesNotExist();
        assertThat(folder.resolve("made.txt")).doesNotExist();
    }
}
