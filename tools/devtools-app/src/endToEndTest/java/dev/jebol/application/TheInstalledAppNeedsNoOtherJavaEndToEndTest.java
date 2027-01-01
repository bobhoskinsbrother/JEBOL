package dev.jebol.application;

import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
@Tag("opens-a-real-window")
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "a .deb is made and unpacked only on Linux")
class TheInstalledAppNeedsNoOtherJavaEndToEndTest {

    private static final String INSTALLED = "opt/dev.jebol.devtools/lib";

    @TempDir
    static Path scratch;

    private static Path deb;
    private static String java;
    private static String tools;

    @BeforeAll
    static void unpackTheApp() throws Exception {
        try (Stream<Path> made = Files.list(Path.of(System.getProperty("jebol.devtoolsPackages")))) {
            deb = made.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
        }
        run("dpkg-deb", "-x", deb.toString(), scratch.toString());
        java = scratch.resolve(INSTALLED).resolve("runtime/bin/java").toString();
        tools = scratch.resolve(INSTALLED).resolve("app/jebol-app/tools/jebol-devtools.jar").toString();
    }

    private static String run(String... command) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(command).directory(scratch.toFile()).redirectErrorStream(true);
        starting.environment().remove("JAVA_HOME");
        starting.environment().put("HOME", Files.createDirectories(scratch.resolve("home")).toString());
        Process running = starting.start();
        running.getOutputStream().close();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", command) + "\n" + said).isZero();
        return said;
    }

    private static String useTools(String... words) throws IOException, InterruptedException {
        return run(Stream.concat(Stream.of(java, "-jar", tools), Stream.of(words)).toArray(String[]::new));
    }

    @Test
    @DisplayName("an app is made, tested and packaged with the Java the installed app carries, and the package runs on a Java of its own")
    void makesTestsAndPackagesAnApp() throws Exception {
        useTools("new", "notes", "--linux", "--web", "--id", "com.example.notes");

        assertThat(useTools("test", "notes")).contains("0 failed");
        useTools("package", "notes", "--linux", "--web");

        Path packaged = scratch.resolve("notes/build/jebol/linux/package");
        try (Stream<Path> made = Files.list(packaged)) {
            Path itsDeb = made.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
            run("dpkg-deb", "-x", itsDeb.toString(), scratch.resolve("notes-installed").toString());
        }
        Path itsJava = scratch.resolve("notes-installed/opt/com.example.notes/lib/runtime/bin/java");
        assertThat(run(itsJava.toString(), "--list-modules")).contains("java.desktop").doesNotContain("jdk.jlink");
        assertThat(scratch.resolve("notes/build/jebol/web")).isDirectoryRecursivelyContaining("glob:**/index.html");
    }

    @Test
    @DisplayName("an app is packaged though the carried Java's files have changed since it was linked, as signing the app changes them on a Mac")
    void packagesWithAJavaThatWasSigned() throws Exception {
        useTools("new", "signed", "--linux", "--id", "com.example.signed");
        Path library = scratch.resolve(INSTALLED).resolve("runtime/lib/libzip.so");
        byte[] asLinked = Files.readAllBytes(library);
        Files.write(library, new byte[]{'s'}, StandardOpenOption.APPEND);
        try {
            useTools("package", "signed", "--linux");
        } finally {
            Files.write(library, asLinked);
        }

        try (Stream<Path> made = Files.list(scratch.resolve("signed/build/jebol/linux/package"))) {
            assertThat(made).anyMatch(path -> path.toString().endsWith(".deb"));
        }
    }

    @Test
    @DisplayName("the Java it carries has what the dev tools use, and is not a whole JDK")
    void carriesOnlyWhatTheToolsUse() throws Exception {
        List<String> modules = run(java, "--list-modules").lines().map(line -> line.replaceFirst("@.*", "")).toList();

        assertThat(modules).contains("jdk.jlink", "jdk.jpackage", "java.desktop", "java.sql", "java.net.http")
                .doesNotContain("jdk.jshell", "jdk.javadoc", "jdk.jconsole", "jdk.hotspot.agent");
    }

    @Test
    @DisplayName("its version is JEBOL's release, and installing it brings the fakeroot that jpackage makes a .deb with")
    void isJebolsReleaseAndBringsFakeroot() throws Exception {
        String release = useTools("version").replaceFirst("(?s)^JEBOL (\\S+),.*", "$1");

        assertThat(run("dpkg-deb", "--field", deb.toString(), "Version").strip()).isEqualTo(release);
        assertThat(run("dpkg-deb", "--field", deb.toString(), "Depends")).contains("fakeroot");
    }
}
