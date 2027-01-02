package dev.jebol.devtools.app;

import dev.jebol.devtools.Carried;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public final class DevtoolsWindow {

    private static final String JEBOL = "runtime/desktop/jebol-full.jar";
    private static final String IDENTITY = "dev.jebol.devtools";
    private static final Path OWN_JAVA = Path.of(System.getProperty("java.home"));
    private static final String COLOUR = "0.120.215";
    private static final String ANY_SCREEN = "--screen=";
    private static final String OWN_WINDOW = "--screen=window";

    private DevtoolsWindow() {
    }

    public static void main(String[] arguments) throws IOException, InterruptedException {
        Path unpacked = Files.createTempDirectory("jebol-devtools-app");
        try {
            System.exit(runIn(unpacked, List.of(arguments)));
        } finally {
            deleteTree(unpacked);
        }
    }

    private static int runIn(Path unpacked, List<String> arguments) throws IOException, InterruptedException {
        Path app = unpacked.resolve("app");
        copyApp(app);
        Path jebol = unpacked.resolve("jebol-full.jar");
        Carried.copy(JEBOL, jebol);
        ProcessBuilder starting = new ProcessBuilder(writeCommand(app, jebol, arguments)).inheritIO();
        if (isJdk(OWN_JAVA)) {
            starting.environment().put("JAVA_HOME", OWN_JAVA.toString());
        }
        Process window = starting.start();
        Thread stopping = new Thread(() -> {
            window.descendants().forEach(ProcessHandle::destroy);
            window.destroy();
            try {
                window.waitFor();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            deleteTree(unpacked);
        });
        Runtime.getRuntime().addShutdownHook(stopping);
        return window.waitFor();
    }

    private static boolean isJdk(Path home) {
        return Stream.of("bin/jpackage", "bin/jpackage.exe").map(home::resolve).anyMatch(Files::exists);
    }

    private static List<String> writeCommand(Path app, Path jebol, List<String> arguments) {
        List<String> command = new ArrayList<>(List.of(
                OWN_JAVA.resolve("bin/java").toString(), "-jar", jebol.toString(),
                "--packaged", IDENTITY, "--carried", app.toString(), "--icon", app.resolve("icon.png").toString(),
                "--app-colour", COLOUR, "--app-files", "machine"));
        if (arguments.contains("--service")) {
            command.add("serve.reb");
        } else {
            List<String> screens = arguments.stream().filter(word -> word.startsWith(ANY_SCREEN)).toList();
            command.addAll(screens.isEmpty() ? List.of(OWN_WINDOW) : screens);
            command.add("main.reb");
        }
        command.add(findToolsJar().toString());
        return command;
    }

    private static Path findToolsJar() {
        try {
            return Path.of(Carried.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }

    private static void copyApp(Path app) throws IOException {
        for (String name : listFiles()) {
            Path target = app.resolve(name);
            Files.createDirectories(target.getParent());
            try (InputStream file = open(name)) {
                Files.copy(file, target);
            }
        }
    }

    private static List<String> listFiles() throws IOException {
        try (InputStream names = open("files.txt")) {
            return new String(names.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }

    private static InputStream open(String name) {
        return DevtoolsWindow.class.getResourceAsStream("carried/" + name);
    }

    private static void deleteTree(Path folder) {
        try (Stream<Path> inside = Files.walk(folder)) {
            inside.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException gone) {
            folder.toFile().deleteOnExit();
        }
    }
}
