package dev.jebol.devtools;

import dev.jebol.devtools.llm.LocalService;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public final class Workbench {

    private static final String IDENTITY = "dev.jebol.devtools";
    private static final String PAGE = "web";
    private static final String WINDOW = "window";
    private static final Duration SERVICE_START = Duration.ofSeconds(25);

    private Workbench() {
    }

    public static Path connectionFile() {
        return dataFolder().resolve("service/connection.reb");
    }

    private static Path dataFolder() {
        Map<String, String> environment = System.getenv();
        String system = System.getProperty("os.name");
        String home = Optional.ofNullable(environment.get("HOME")).filter(value -> !value.isEmpty())
                .orElse(System.getProperty("user.home"));
        if (system.startsWith("Windows")) {
            return Path.of(environment.getOrDefault("APPDATA", home + "/AppData/Roaming"), IDENTITY);
        }
        if (system.startsWith("Mac")) {
            return Path.of(home, "Library", "Application Support", IDENTITY);
        }
        return Optional.ofNullable(environment.get("XDG_DATA_HOME")).filter(value -> value.startsWith("/"))
                .map(Path::of).orElseGet(() -> Path.of(home, ".local", "share")).resolve(IDENTITY);
    }

    static int ask(String java, Path tools, List<String> request, PrintStream out) {
        try {
            Path runtime = prepare(java, tools);
            List<String> command = starting(java, runtime, false, 0);
            command.add("terminal-request.reb");
            command.addAll(request);
            Process terminal = launching(command, runtime).start();
            try (var answer = terminal.getInputStream()) {
                answer.transferTo(out);
                return terminal.waitFor();
            } finally {
                terminal.destroy();
            }
        } catch (IOException problem) {
            throw new PackagingRefused("cannot ask the dev tools' service: " + problem.getMessage());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new PackagingRefused("waiting for the dev tools' service was interrupted");
        }
    }

    static void open(String java, Path tools, Optional<Path> folder, Optional<String> screen,
                     Optional<String> askedPort, PrintStream out) {
        String place = screen.orElseGet(Workbench::defaultScreen);
        if (!List.of(WINDOW, PAGE).contains(place)) {
            throw new PackagingRefused("choose --screen=window or --screen=web");
        }
        int port = pagePort(askedPort, place, "--port");
        Optional<Path> app = folder.map(Path::toAbsolutePath).map(Path::normalize);
        app.filter(path -> !Files.isRegularFile(path.resolve("app.reb"))).ifPresent(path -> {
            throw new PackagingRefused("there is no app.reb in " + path);
        });
        try {
            Path runtime = prepare(java, tools);
            List<String> command = starting(java, runtime, true, port);
            command.addAll(List.of("--screen=" + place, "open-window.reb", tools.toString()));
            app.map(Path::toString).ifPresent(command::add);
            startViewer(command, runtime, out);
        } catch (IOException problem) {
            throw new PackagingRefused("cannot open the dev tools' workbench: " + problem.getMessage());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new PackagingRefused("opening the workbench was interrupted");
        }
    }

    static void startService(String java, Path tools) {
        try {
            prepare(java, tools);
        } catch (IOException problem) {
            throw new PackagingRefused("cannot start the dev tools' service: " + problem.getMessage());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new PackagingRefused("starting the dev tools' service was interrupted");
        }
    }

    static int pagePort(Optional<String> port, String screen, String option) {
        if (port.isEmpty()) {
            return 0;
        }
        if (!PAGE.equals(screen)) {
            throw new PackagingRefused("use " + option + " with --screen=web");
        }
        try {
            int number = Integer.parseInt(port.get());
            if (number >= 0 && number <= 65535) {
                return number;
            }
        } catch (NumberFormatException unreadable) {
            throw new PackagingRefused("the page port must be a number between 0 and 65535");
        }
        throw new PackagingRefused("the page port must be a number between 0 and 65535");
    }

    static String defaultScreen() {
        Map<String, String> environment = System.getenv();
        if (!environment.getOrDefault("SSH_CONNECTION", "").isBlank()) {
            return PAGE;
        }
        String system = System.getProperty("os.name");
        if (system.startsWith("Mac") || system.startsWith("Windows")) {
            return WINDOW;
        }
        return environment.getOrDefault("DISPLAY", "").isBlank()
                && environment.getOrDefault("WAYLAND_DISPLAY", "").isBlank() ? PAGE : WINDOW;
    }

    private static Path prepare(String java, Path tools) throws IOException, InterruptedException {
        Path data = Files.createDirectories(dataFolder());
        try (FileChannel opening = FileChannel.open(data.resolve("open.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            FileLock opened = opening.lock();
            try {
                return prepareUnderLock(java, tools, data);
            } finally {
                opened.release();
            }
        }
    }

    private static Path prepareUnderLock(String java, Path tools, Path data) throws IOException, InterruptedException {
        String stamp = Files.getLastModifiedTime(tools).toMillis() + "-" + Files.size(tools);
        Path runtime = data.resolve("workbench").resolve(stamp);
        Path ready = runtime.resolve("ready");
        if (Files.notExists(ready)) {
            Carried.copy("runtime/desktop/jebol-full.jar", runtime.resolve("jebol-full.jar"));
            Carried.copyFolder("workbench", runtime.resolve("app"));
            Files.createFile(ready);
        }
        if (!LocalService.isRunning()) {
            startService(java, runtime, tools, data.resolve("service.log"));
        }
        return runtime;
    }

    private static List<String> starting(String java, Path runtime, boolean browserUsesPort, int port) {
        Path app = runtime.resolve("app");
        List<String> command = new ArrayList<>();
        command.add(java);
        if (browserUsesPort) {
            command.addAll(List.of("-Djebol.screen.port=" + port, "-Djebol.screen.ssh=true"));
        }
        command.addAll(List.of("-jar", runtime.resolve("jebol-full.jar").toString(),
                "--packaged", IDENTITY, "--carried", app.toString(), "--icon", app.resolve("icon.png").toString(),
                "--app-colour", "0.120.215", "--app-files", "machine"));
        return command;
    }

    private static ProcessBuilder launching(List<String> command, Path runtime) {
        return new ProcessBuilder(command).directory(runtime.resolve("app").toFile()).redirectErrorStream(true);
    }

    private static void startService(String java, Path runtime, Path tools, Path log)
            throws IOException, InterruptedException {
        List<String> command = starting(java, runtime, false, 0);
        command.addAll(List.of("serve.reb", tools.toString()));
        String ended = readConnection();
        Process service = launching(command, runtime).redirectOutput(log.toFile()).start();
        boolean started = false;
        try {
            service.getOutputStream().close();
            long deadline = System.nanoTime() + SERVICE_START.toNanos();
            while (!started && System.nanoTime() < deadline) {
                boolean exited = service.waitFor(50, TimeUnit.MILLISECONDS);
                String connection = readConnection();
                started = !connection.isEmpty() && !connection.equals(ended);
                if (exited) {
                    break;
                }
            }
            if (!started) {
                throw new PackagingRefused("the dev tools' service could not start: " + Files.readString(log).strip());
            }
        } finally {
            if (!started) {
                service.destroy();
            }
        }
    }

    private static String readConnection() {
        try {
            return Files.readString(connectionFile());
        } catch (IOException missing) {
            return "";
        }
    }

    private static void startViewer(List<String> command, Path runtime, PrintStream out)
            throws IOException, InterruptedException {
        Process viewer = launching(command, runtime).start();
        Thread stopping = new Thread(viewer::destroy, "close the workbench");
        Runtime.getRuntime().addShutdownHook(stopping);
        try (InputStream said = viewer.getInputStream()) {
            said.transferTo(out);
            if (viewer.waitFor() != 0) {
                throw new PackagingRefused("the workbench ended with status " + viewer.exitValue());
            }
        } finally {
            viewer.destroy();
            Runtime.getRuntime().removeShutdownHook(stopping);
        }
    }
}
