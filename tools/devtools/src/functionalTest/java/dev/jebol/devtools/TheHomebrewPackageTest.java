package dev.jebol.devtools;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.gradle.testkit.runner.BuildResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC}, because = "Homebrew is for Linux and macOS")
class TheHomebrewPackageTest {

    private static final String LONG_NAME = "a-page-" + "of-many-".repeat(15) + "words.txt";

    private static final String FOR_A_PACKAGE_MANAGER = ATestApp.COMPLETE_APP_REB.replace("""
            summary:   "Quick notes that sync nowhere"
            """, """
            summary:   "Quick notes, at #{1 + 1} the price"
            """) + """
            files:     machine
            command:   notes-cli
            downloads: https://example.com/notes/v:version
            licence:   "MIT"
            entry:     %"start here/it's $HOME.reb"
            """;

    private static final String SAYS_WHAT_IT_HEARD = """
            REBOL [title: "Notes"]
            print ["heard" mold system/options/args]
            print ["sqlite" either error? try [import 'sqlite] ["absent"]["present"]]
            typed: join system/options/path %typed.txt
            if exists? typed [print read/string typed]
            quit/return 3
            """;

    private record Ended(int status, String output) {
    }

    @TempDir
    static Path directory;

    private static BuildResult made;
    private static Path archive;
    private static Path unpacked;
    private static String formula;

    @BeforeAll
    static void packageTheApp() throws Exception {
        AnAppBuild build = AnAppBuild.of(ATestApp.completeIn(directory)
                .withAppReb(FOR_A_PACKAGE_MANAGER)
                .withFile("start here/it's $HOME.reb", SAYS_WHAT_IT_HEARD)
                .withFile("pages/" + LONG_NAME, "a page")
                .withFile("pages/überschrift.txt", "eine Seite")
                .withFile(".env", "PASSWORD=secret"));
        made = build.run("packageBrew");
        archive = directory.resolve("build/jebol/brew/downloads/notes-cli-1.2.3.tar.gz");
        formula = build.read("build/jebol/brew/tap/Formula/notes-cli.rb");
        unpacked = Files.createDirectories(directory.resolve("unpacked here"));
        assertThat(run(List.of("tar", "-xzf", archive.toString(), "-C", unpacked.toString()))).isEqualTo(new Ended(0, ""));
    }

    private static Ended run(List<String> command) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(command).redirectErrorStream(true).directory(directory.toFile());
        starting.environment().put("JAVA_HOME", System.getProperty("java.home"));
        starting.environment().put("XDG_DATA_HOME", directory.resolve("kept").toString());
        Process running = starting.start();
        running.getOutputStream().close();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ended(running.waitFor(), output);
    }

    private static List<String> listUnpacked() throws IOException {
        try (Stream<Path> walked = Files.walk(unpacked)) {
            return walked.filter(Files::isRegularFile)
                    .map(file -> unpacked.relativize(file).toString().replace('\\', '/')).toList();
        }
    }

    @Test
    @DisplayName("the archive has one folder, with the command, JEBOL, the extensions and the app's files, and no Java")
    void theArchiveCarriesTheApp() throws IOException {
        assertThat(listUnpacked()).contains(
                "notes-cli-1.2.3/notes-cli",
                "notes-cli-1.2.3/jebol.jar",
                "notes-cli-1.2.3/jebol-sqlite.jar",
                "notes-cli-1.2.3/jebol-postgres.jar",
                "notes-cli-1.2.3/jebol-app-icon.png",
                "notes-cli-1.2.3/jebol-app/start here/it's $HOME.reb",
                "notes-cli-1.2.3/jebol-app/pages/" + LONG_NAME,
                "notes-cli-1.2.3/jebol-app/pages/überschrift.txt");
        assertThat(listUnpacked()).allMatch(name -> name.startsWith("notes-cli-1.2.3/"))
                .noneMatch(name -> name.endsWith("/java") || name.contains("/runtime/"));
    }

    @Test
    @DisplayName("the app's secrets and app.reb are not in the archive")
    void theArchiveCarriesNoSecret() throws IOException {
        assertThat(listUnpacked()).noneMatch(name -> name.endsWith(".env") || name.endsWith("/app.reb"));
    }

    @Test
    @DisplayName("the command starts the app with the words typed after it and the folder it is typed in, and ends with the app's status")
    void theCommandStartsTheApp() throws Exception {
        Files.writeString(directory.resolve("typed.txt"), "found where it was typed");

        Ended ended = run(List.of(unpacked.resolve("notes-cli-1.2.3/notes-cli").toString(), "add", "two words", "$HOME"));

        assertThat(ended.output()).isEqualTo("""
                heard ["add" "two words" "$HOME"]
                sqlite present
                found where it was typed
                """);
        assertThat(ended.status()).isEqualTo(3);
    }

    @Test
    @DisplayName("the formula names the archive where the downloads are, with its checksum, and Homebrew's Java of the build")
    void theFormulaNamesTheArchive() throws Exception {
        String checksum = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(archive)));

        assertThat(formula)
                .startsWith("class NotesCli < Formula\n")
                .contains("""
                        homepage "https://example.com/notes"
                        """.indent(2))
                .contains("""
                        url "https://example.com/notes/v1.2.3/notes-cli-1.2.3.tar.gz"
                        """.indent(2))
                .contains("""
                        sha256 "%s"
                        """.formatted(checksum).indent(2))
                .contains("""
                        license "MIT"
                        """.indent(2))
                .contains("""
                        depends_on "openjdk@%d"
                        """.formatted(Runtime.version().feature()).indent(2))
                .contains("""
                        Language::Java.java_home_env("%d")
                        """.formatted(Runtime.version().feature()).strip());
    }

    @Test
    @DisplayName("what the formula says is text to Ruby, and never run")
    void theFormulaRunsNothingOfTheApps() {
        assertThat(formula).contains("""
                desc "Quick notes, at \\#{1 + 1} the price"
                """.indent(2));
    }

    @Test
    @DisplayName("the build says where each file goes")
    void theBuildSaysWhereEachGoes() {
        assertThat(made.getOutput())
                .contains("notes-cli-1.2.3.tar.gz, to put at https://example.com/notes/v1.2.3/notes-cli-1.2.3.tar.gz")
                .contains("notes-cli.rb, to put in the Formula folder of your tap");
    }
}
