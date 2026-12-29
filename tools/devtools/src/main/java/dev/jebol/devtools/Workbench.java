package dev.jebol.devtools;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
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
    private static final String PAGE_ADDRESS_BEFORE = "Screen: a page at ";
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
        int port = pagePort(askedPort, place);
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

    private static int pagePort(Optional<String> port, String screen) {
        if (port.isEmpty()) {
            return 0;
        }
        if (!PAGE.equals(screen)) {
            throw new PackagingRefused("use --port with the browser workbench");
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

    private static String defaultScreen() {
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
        if (Files.notExists(connectionFile())) {
            startService(java, runtime, tools, data.resolve("service.log"));
        }
        return runtime;
    }

    private static List<String> starting(String java, Path runtime, boolean browserUsesPort, int port) {
        Path app = runtime.resolve("app");
        List<String> command = new ArrayList<>();
        command.add(java);
        if (browserUsesPort) {
            command.add("-Djebol.screen.port=" + port);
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
        Process service = launching(command, runtime).redirectOutput(log.toFile()).start();
        try {
            service.getOutputStream().close();
            long deadline = System.nanoTime() + SERVICE_START.toNanos();
            while (Files.notExists(connectionFile()) && System.nanoTime() < deadline) {
                if (service.waitFor(50, TimeUnit.MILLISECONDS)) {
                    break;
                }
            }
            if (!Files.isRegularFile(connectionFile())) {
                throw new PackagingRefused("the dev tools' service could not start: " + Files.readString(log).strip());
            }
        } finally {
            if (!Files.isRegularFile(connectionFile())) {
                service.destroy();
            }
        }
    }

    private static void startViewer(List<String> command, Path runtime, PrintStream out)
            throws IOException, InterruptedException {
        Process viewer = launching(command, runtime).start();
        Thread stopping = new Thread(viewer::destroy, "close the workbench");
        Runtime.getRuntime().addShutdownHook(stopping);
        try (BufferedReader said = new BufferedReader(new InputStreamReader(viewer.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = said.readLine(); line != null; line = said.readLine()) {
                out.println(line);
                if (line.startsWith(PAGE_ADDRESS_BEFORE)) {
                    String address = line.substring(PAGE_ADDRESS_BEFORE.length()).split(" ", 2)[0];
                    out.println(sshForwarding(URI.create(address).getPort()));
                }
            }
            if (viewer.waitFor() != 0) {
                throw new PackagingRefused("the workbench ended with status " + viewer.exitValue());
            }
        } finally {
            viewer.destroy();
            Runtime.getRuntime().removeShutdownHook(stopping);
        }
    }

    private static String sshForwarding(int pagePort) {
        String[] ssh = System.getenv().getOrDefault("SSH_CONNECTION", "").strip().split("\\s+");
        String machine = ssh.length == 4 ? ssh[2] : machineName();
        String sshPort = ssh.length == 4 && !ssh[3].equals("22") ? " -p " + ssh[3] : "";
        return "ssh -L " + pagePort + ":127.0.0.1:" + pagePort + sshPort
                + " " + System.getProperty("user.name") + "@" + machine;
    }

    private static String machineName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException unnamed) {
            return "this-machine";
        }
    }
}
