package dev.jebol.adapter.host;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ALongClassPathKeepsEachArgumentWholeTest {

    private static final Duration A_CHILD_JVM_STARTING_ON_A_BUSY_MACHINE = Duration.ofSeconds(30);
    private static final int LONGEST_LINE_CMD_READS = 8191;

    @TempDir
    Path folder;

    private Properties propertiesWithLongClassPath() {
        String padding = IntStream.range(0, 200)
                .mapToObj(number -> folder.resolve("a-library-that-is-not-there-" + number + ".jar").toString())
                .collect(Collectors.joining(File.pathSeparator));
        assertThat(padding).hasSizeGreaterThan(LONGEST_LINE_CMD_READS);
        Properties properties = new Properties();
        properties.putAll(System.getProperties());
        properties.setProperty("java.class.path",
                System.getProperty("java.class.path") + File.pathSeparator + padding);
        return properties;
    }

    private String answerTo(String source) {
        Bounds bounds = Bounds.standard().withTimeLimit(A_CHILD_JVM_STARTING_ON_A_BUSY_MACHINE);
        for (HostService service : HostService.values()) {
            bounds = bounds.grant(service);
        }
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(FileSystemPort.rootFileSystem(folder))
                        .withEnvironment(new ProcessEnvironment())
                        .withProcesses(new JavaProcess())
                        .withMachine(new JavaMachine(propertiesWithLongClassPath())),
                OutputPort.discard(),
                bounds);
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a program started through system/options/boot reads each argument whole, and none of them is run")
    void readsEachArgumentWhole() {
        assertThat(answerTo("""
                write %child.r3 {REBOL [] write %heard.txt mold system/options/args}
                given: [{a&echo x>made.txt} {b" "c} {d e\\}]
                call/wait join reduce [to-local-file system/options/boot "child.r3"] given
                heard: to string! read %heard.txt
                either heard = mold/flat given ['whole] [heard]""")).isEqualTo("whole");
        assertThat(folder.resolve("made.txt")).doesNotExist();
    }
}
