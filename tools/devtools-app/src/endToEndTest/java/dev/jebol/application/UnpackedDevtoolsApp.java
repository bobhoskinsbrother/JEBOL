package dev.jebol.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static dev.jebol.testing.OnEachTarget.elsewhere;
import static dev.jebol.testing.OnEachTarget.expected;
import static dev.jebol.testing.OnEachTarget.on;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;
import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

record UnpackedDevtoolsApp(Path made, Path java, Path tools) {

    private static final Path PACKAGES = Path.of(System.getProperty("jebol.devtoolsPackages"));

    static UnpackedDevtoolsApp in(Path folder) throws IOException, InterruptedException {
        Path made = findMade(PACKAGES, expected(on(DESKTOP_MAC, ".app"), on(DESKTOP_WINDOWS, ".zip"), elsewhere(".deb")));
        unpack(made, folder);
        Path runtime = folder.resolve(expected(
                on(DESKTOP_MAC, "JEBOL Devtools.app/Contents/runtime/Contents/Home/bin/java"),
                on(DESKTOP_WINDOWS, "JEBOL Devtools/runtime/bin/java.exe"),
                elsewhere("opt/dev.jebol.devtools/lib/runtime/bin/java")));
        Path tools = folder.resolve(expected(
                on(DESKTOP_MAC, "JEBOL Devtools.app/Contents/app"),
                on(DESKTOP_WINDOWS, "JEBOL Devtools/app"),
                elsewhere("opt/dev.jebol.devtools/lib/app"))).resolve("jebol-app/tools/jebol-devtools.jar");
        return new UnpackedDevtoolsApp(made, runtime, tools);
    }

    static Path findMade(Path packages, String ending) throws IOException {
        try (Stream<Path> made = Files.list(packages)) {
            return made.filter(path -> path.toString().endsWith(ending)).findFirst().orElseThrow();
        }
    }

    static void unpack(Path made, Path folder) throws IOException, InterruptedException {
        Files.createDirectories(folder);
        String from = made.toString();
        String into = folder.toString();
        run(folder, expected(
                on(DESKTOP_MAC, new String[]{"ditto", from, folder.resolve(made.getFileName()).toString()}),
                on(DESKTOP_WINDOWS, new String[]{"tar", "-x", "-f", from, "-C", into}),
                elsewhere(new String[]{"dpkg-deb", "-x", from, into})));
    }

    static String run(Path home, String... command) throws IOException, InterruptedException {
        ProcessBuilder starting = new ProcessBuilder(command).directory(home.toFile()).redirectErrorStream(true);
        starting.environment().remove("JAVA_HOME");
        starting.environment().put("HOME", Files.createDirectories(home.resolve("home")).toString());
        Process running = starting.start();
        running.getOutputStream().close();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", command) + "\n" + said).isZero();
        return said;
    }

    String use(Path folder, String... words) throws IOException, InterruptedException {
        return run(folder, Stream.concat(Stream.of(java.toString(), "-jar", tools.toString()), Stream.of(words))
                .toArray(String[]::new));
    }
}
