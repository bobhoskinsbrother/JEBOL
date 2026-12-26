package dev.jebol.dev;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

final class InstalledTool implements DeviceTool {

    private static final String PLATFORM_TOOLS = "platform-tools";
    private static final List<String> ADB = List.of("adb", "adb.exe");
    private static final Path XCRUN = Path.of("/usr/bin/xcrun");
    private static final String SERVER_FOR_THE_APP = "SIMCTL_CHILD_JEBOL_DEV_SERVER";

    private final String name;
    private final List<String> command;
    private final Map<String, String> environment;
    private final Set<Process> running = new HashSet<>();
    private boolean isClosed;

    private InstalledTool(String name, List<String> command, Map<String, String> environment) {
        this.name = name;
        this.command = command;
        this.environment = environment;
    }

    static InstalledTool adb(Map<String, String> environment, Path home) {
        return Stream.of(environment.get("ANDROID_HOME"), environment.get("ANDROID_SDK_ROOT"),
                        home.resolve("Android/Sdk").toString(), home.resolve("Library/Android/sdk").toString())
                .filter(sdk -> sdk != null && !sdk.isEmpty())
                .flatMap(sdk -> ADB.stream().map(file -> Path.of(sdk, PLATFORM_TOOLS, file)))
                .filter(Files::isRegularFile)
                .findFirst().map(found -> new InstalledTool("adb", List.of(found.toString()), Map.of()))
                .orElseThrow(() -> new IllegalArgumentException("running an app on a phone needs adb, from the Android "
                        + "SDK's platform tools: set ANDROID_HOME to where the SDK is"));
    }

    static InstalledTool simctl(int serverPort) {
        if (!Files.isExecutable(XCRUN)) {
            throw new IllegalArgumentException("the iOS simulator is part of Xcode, which runs on a Mac");
        }
        return new InstalledTool("simctl", List.of(XCRUN.toString(), "simctl"),
                Map.of(SERVER_FOR_THE_APP, Integer.toString(serverPort)));
    }

    @Override
    public String run(List<String> arguments) {
        StringBuilder said = new StringBuilder();
        int status = attend(arguments, output -> said.append(output).append('\n'));
        if (status != 0) {
            throw new ToolRefused(write(arguments) + " failed: " + said.toString().strip());
        }
        return said.toString();
    }

    @Override
    public void follow(List<String> arguments, Consumer<String> line) {
        attend(arguments, line);
    }

    @Override
    public synchronized void close() {
        isClosed = true;
        running.forEach(Process::destroy);
    }

    private String write(List<String> arguments) {
        return name + " " + String.join(" ", arguments);
    }

    private int attend(List<String> arguments, Consumer<String> line) {
        Process started = start(arguments);
        try (BufferedReader said = started.inputReader(StandardCharsets.UTF_8)) {
            started.getOutputStream().close();
            said.lines().forEach(line);
            return started.waitFor();
        } catch (IOException | UncheckedIOException unread) {
            throw new ToolRefused(write(arguments) + " failed: " + unread.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ToolRefused(write(arguments) + " was interrupted");
        } finally {
            forget(started);
        }
    }

    private synchronized Process start(List<String> arguments) {
        if (isClosed) {
            throw new ToolRefused(name + " is no longer used");
        }
        try {
            ProcessBuilder building = new ProcessBuilder(
                    Stream.concat(command.stream(), arguments.stream()).toList()).redirectErrorStream(true);
            building.environment().putAll(environment);
            Process started = building.start();
            running.add(started);
            return started;
        } catch (IOException unstarted) {
            throw new ToolRefused(name + " could not be started: " + unstarted.getMessage());
        }
    }

    private synchronized void forget(Process ended) {
        ended.destroy();
        running.remove(ended);
    }
}
