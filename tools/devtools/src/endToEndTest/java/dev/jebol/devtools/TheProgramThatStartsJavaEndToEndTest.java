package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
@RunsOn(value = DESKTOP_WINDOWS, because = "the program is Windows' own, compiled there, for WinGet takes no script")
class TheProgramThatStartsJavaEndToEndTest {

    private static final int NOT_HERE = 99;

    private static final String STANDS_FOR_JAVA = """
            static class Java {
                static int Main(string[] words) {
                    foreach (string word in words) System.Console.WriteLine("[" + word + "]");
                    return 4;
                }
            }
            """;

    private record Ended(int status, List<String> said, String complained) {
    }

    @TempDir
    static Path directory;

    private static Path program;
    private static Path javaHome;

    @BeforeAll
    static void compile() throws Exception {
        Workshop workshop = new Workshop(Path.of(System.getProperty("jebol.commandDeclaration")), directory, true,
                () -> Path.of(System.getProperty("java.home")), List::of, new OwnPrograms(), told -> { }, told -> { });
        AppDeclaration declaration = workshop.readDeclaration();
        Path icon = directory.resolve("icon.ico");
        IcoFile.write(IconImage.read(declaration.icon()), icon);
        program = directory.resolve("in a folder/jebol.exe");
        new StartProgram(declaration, new Launched("a.Main", List.of("-Done=1", "-Dtwo=2"), List.of(), List.of()), NOT_HERE,
                "Example.Java.99").compile(icon, program, workshop);

        javaHome = Files.createDirectories(directory.resolve("java home"));
        Path source = Files.writeString(directory.resolve("Java.cs"), STANDS_FOR_JAVA);
        Files.createDirectories(javaHome.resolve("bin"));
        workshop.run(List.of(System.getenv("SystemRoot") + "\\Microsoft.NET\\Framework64\\v4.0.30319\\csc.exe", "/nologo",
                "/out:" + javaHome.resolve("bin/java.exe"), source.toString()), directory, Map.of(), "not compiled");
    }

    private static Ended start(Optional<Path> home, String... words) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(Stream.concat(Stream.of(program.toString()), Stream.of(words)).toList());
        Path complaints = directory.resolve("complaints.txt");
        starting.redirectError(complaints.toFile()).environment().remove("JAVA_HOME");
        home.ifPresent(named -> starting.environment().put("JAVA_HOME", named.toString()));
        Process running = starting.start();
        running.getOutputStream().close();
        List<String> said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        return new Ended(running.waitFor(), said, Files.readString(complaints));
    }

    private static Optional<Path> homeOfJava(String version) throws IOException {
        Files.writeString(javaHome.resolve("release"), """
                IMPLEMENTOR="Example"
                JAVA_VERSION="%s"
                """.formatted(version));
        return Optional.of(javaHome);
    }

    @Test
    @DisplayName("with no Java of that version it says what to type to install it, and ends with status 1")
    void saysHowToGetJava() throws Exception {
        Ended ended = start(Optional.empty(), "anything");

        assertThat(ended.status()).isEqualTo(1);
        assertThat(ended.said()).isEmpty();
        assertThat(ended.complained()).contains("jebol needs Java 99", "winget install Example.Java.99");
    }

    @Test
    @DisplayName("JAVA_HOME's is started when it is of that version, with the words as they were typed, and its status is the program's")
    void startsTheJavaOfJavaHome() throws Exception {
        Ended ended = start(homeOfJava("99.0.1"), "two words", "", "c:\\folder\\", "*.cs", "plain");

        assertThat(ended.said()).containsExactly("[-Done=1]", "[-Dtwo=2]", "[-cp]",
                "[" + program.resolveSibling("app") + "\\*]", "[a.Main]", "[two words]", "[]", "[c:\\folder\\]", "[*.cs]", "[plain]");
        assertThat(ended.status()).isEqualTo(4);
        assertThat(ended.complained()).isEmpty();
    }

    @Test
    @DisplayName("JAVA_HOME's is started when its version is that number alone, as a first release's is")
    void startsAFirstRelease() throws Exception {
        assertThat(start(homeOfJava("99")).status()).isEqualTo(4);
    }

    @Test
    @DisplayName("JAVA_HOME's is not started when it is another version, older, later or one that only begins with the same digits")
    void leavesAnotherVersionAlone() throws Exception {
        for (String version : List.of("98.0.2", "100", "990.0.1")) {
            Ended ended = start(homeOfJava(version));

            assertThat(ended.status()).as(version).isEqualTo(1);
            assertThat(ended.complained()).as(version).contains("needs Java 99");
        }
    }

    @Test
    @DisplayName("a JAVA_HOME that is not there is as none")
    void leavesAMissingHomeAlone() throws Exception {
        assertThat(start(Optional.of(directory.resolve("gone"))).status()).isEqualTo(1);
    }
}
