package org.jebol.adapter.cli;

import org.jebol.adapter.host.AppActivation;
import org.jebol.adapter.host.AwtTrayPresence;
import org.jebol.adapter.host.DesktopBackground;
import org.jebol.adapter.host.LaunchdAgents;
import org.jebol.adapter.host.LinuxBackground;
import org.jebol.adapter.host.MacBackground;
import org.jebol.adapter.host.MacKeepAwake;
import org.jebol.adapter.host.ScheduledTasks;
import org.jebol.adapter.host.SystemdTimers;
import org.jebol.adapter.host.TrayPresence;
import org.jebol.adapter.host.WindowsAccount;
import org.jebol.adapter.host.WindowsBackground;
import org.jebol.adapter.host.WindowsKeepAwake;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class LaunchedBackground implements AutoCloseable {

    private static final String SOCKET_SUFFIX = ".socket";
    private static final String SOCKET_IN_APPS_OWN_FOLDER = "app.socket";
    private static final String USER_MANAGER = "--user";
    private static final Path SYSTEM_UNITS = Path.of("/etc/systemd/system");

    private final BackgroundPort port;
    private final Optional<DesktopBackground> desktop;
    private final Optional<Path> socket;
    private Optional<AppActivation> listening = Optional.empty();

    private LaunchedBackground(BackgroundPort port, Optional<DesktopBackground> desktop, Optional<Path> socket) {
        this.port = port;
        this.desktop = desktop;
        this.socket = socket;
    }

    static LaunchedBackground forLaunch(Optional<PackagedApp> packaged, Optional<String> launcher, boolean isService,
                                        String systemName, Map<String, String> environment, String userHome) {
        if (packaged.isEmpty()) {
            return new LaunchedBackground(new BareScriptBackground(), Optional.empty(), Optional.empty());
        }
        String system = systemName.toLowerCase(Locale.ROOT);
        if (launcher.isPresent() && system.startsWith("windows")) {
            return onWindows(packaged.get(), Path.of(launcher.get()), environment, userHome);
        }
        if (launcher.isPresent() && system.startsWith("mac")) {
            return onMac(packaged.get(), Path.of(launcher.get()), userHome);
        }
        if (launcher.isEmpty() || !system.startsWith("linux")) {
            return new LaunchedBackground(BackgroundPort.none(), Optional.empty(), Optional.empty());
        }
        String identity = packaged.get().identity();
        SystemdTimers timers = new SystemdTimers(identity, Path.of(launcher.get()));
        LinuxBackground linux = isService
                ? new LinuxBackground(timers, SYSTEM_UNITS, arguments -> runSystemctl(List.of(), arguments),
                        TrayPresence.none(), Clock.systemDefaultZone(), true)
                : new LinuxBackground(timers, userUnitFolder(environment, userHome),
                        arguments -> runSystemctl(List.of(USER_MANAGER), arguments),
                        new AwtTrayPresence(identity, packaged.get().icon()), Clock.systemDefaultZone());
        return new LaunchedBackground(linux, Optional.of(linux),
                Optional.of(runtimeFolder(environment).resolve(identity + SOCKET_SUFFIX)));
    }

    private static LaunchedBackground onWindows(PackagedApp app, Path launcher, Map<String, String> environment,
                                                String userHome) {
        Path folder = Optional.ofNullable(environment.get("LOCALAPPDATA")).map(Path::of)
                .orElseGet(() -> Path.of(userHome, "AppData", "Local")).resolve(app.identity());
        WindowsBackground windows = new WindowsBackground(
                new ScheduledTasks(app.identity(), launcher, WindowsAccount.currentUserSid()), folder,
                arguments -> runCommand(List.of("schtasks"), arguments),
                new AwtTrayPresence(app.identity(), app.icon()), new WindowsKeepAwake(), Clock.systemDefaultZone());
        return new LaunchedBackground(windows, Optional.of(windows),
                Optional.of(folder.resolve(SOCKET_IN_APPS_OWN_FOLDER)));
    }

    private static LaunchedBackground onMac(PackagedApp app, Path launcher, String userHome) {
        Path library = Path.of(userHome, "Library");
        MacBackground mac = new MacBackground(new LaunchdAgents(app.identity(), launcher),
                library.resolve("LaunchAgents"),
                library.resolve("Application Support").resolve("JEBOL").resolve(app.identity() + ".scheduled"),
                arguments -> runCommand(List.of("launchctl"), arguments),
                new AwtTrayPresence(app.identity(), app.icon()), new MacKeepAwake(), Clock.systemDefaultZone());
        return new LaunchedBackground(mac, Optional.of(mac),
                Optional.of(library.resolve("Caches").resolve(app.identity() + SOCKET_SUFFIX)));
    }

    BackgroundPort port() {
        return port;
    }

    boolean rearmIfEarly(Fired fired) {
        return desktop.map(background -> background.rearmIfEarly(fired)).orElse(false);
    }

    boolean handOverToRunningApp(Fired fired) {
        return socket.map(path -> AppActivation.handOver(path, fired)).orElse(false);
    }

    Optional<String> hearAsStartingAndFindScript(Fired fired) {
        Optional<String> script = desktop.flatMap(background -> background.find(fired.name())).map(Firing::script);
        desktop.ifPresent(background -> background.hear(new Fired(fired.kind(), fired.name(), true)));
        return script;
    }

    void listen() {
        if (desktop.isPresent() && socket.isPresent()) {
            listening = Optional.of(AppActivation.listen(socket.get(), desktop.get()::hear));
        }
    }

    @Override
    public void close() {
        listening.ifPresent(AppActivation::close);
    }

    private static Path userUnitFolder(Map<String, String> environment, String userHome) {
        return Optional.ofNullable(environment.get("XDG_CONFIG_HOME"))
                .filter(value -> value.startsWith("/"))
                .map(Path::of)
                .orElseGet(() -> Path.of(userHome, ".config"))
                .resolve("systemd").resolve("user");
    }

    private static Path runtimeFolder(Map<String, String> environment) {
        return Optional.ofNullable(environment.get("XDG_RUNTIME_DIR"))
                .filter(value -> value.startsWith("/"))
                .map(Path::of)
                .orElseGet(() -> Path.of(System.getProperty("java.io.tmpdir")));
    }

    private static void runSystemctl(List<String> manager, List<String> arguments) {
        List<String> program = new ArrayList<>(List.of("systemctl"));
        program.addAll(manager);
        runCommand(program, arguments);
    }

    private static void runCommand(List<String> program, List<String> arguments) {
        List<String> command = new ArrayList<>(program);
        command.addAll(arguments);
        try {
            Process running = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (running.waitFor() != 0) {
                throw new BackgroundPort.Unreachable(String.join(" ", command) + " failed with " + running.exitValue());
            }
        } catch (IOException unstarted) {
            throw new BackgroundPort.Unreachable(program.getFirst() + " could not be started: " + unstarted.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BackgroundPort.Unreachable(String.join(" ", command) + " was interrupted");
        }
    }
}
