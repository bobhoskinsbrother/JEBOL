package org.jebol.adapter.cli;

import org.jebol.adapter.host.AppActivation;
import org.jebol.adapter.host.AwtTrayPresence;
import org.jebol.adapter.host.LinuxBackground;
import org.jebol.adapter.host.SystemdTimers;
import org.jebol.adapter.host.TrayPresence;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;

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
    private static final String USER_MANAGER = "--user";
    private static final Path SYSTEM_UNITS = Path.of("/etc/systemd/system");

    private final BackgroundPort port;
    private final Optional<LinuxBackground> linux;
    private final Optional<Path> socket;
    private Optional<AppActivation> listening = Optional.empty();

    private LaunchedBackground(BackgroundPort port, Optional<LinuxBackground> linux, Optional<Path> socket) {
        this.port = port;
        this.linux = linux;
        this.socket = socket;
    }

    static LaunchedBackground forLaunch(Optional<PackagedApp> packaged, Optional<String> launcher, boolean isService,
                                        String systemName, Map<String, String> environment, String userHome) {
        if (packaged.isEmpty()) {
            return new LaunchedBackground(new BareScriptBackground(), Optional.empty(), Optional.empty());
        }
        if (launcher.isEmpty() || !systemName.toLowerCase(Locale.ROOT).startsWith("linux")) {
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

    BackgroundPort port() {
        return port;
    }

    boolean handOverToRunningApp(Fired fired) {
        return socket.map(path -> AppActivation.handOver(path, fired)).orElse(false);
    }

    Optional<String> hearAsStartingAndFindScript(Fired fired) {
        Optional<String> script = linux.flatMap(background -> background.listScheduled().stream()
                .map(Scheduled::firing)
                .filter(firing -> firing.name().equals(fired.name()))
                .findFirst()
                .map(Firing::script));
        linux.ifPresent(background -> background.hear(new Fired(fired.kind(), fired.name(), true)));
        return script;
    }

    void listen() {
        if (linux.isPresent() && socket.isPresent()) {
            listening = Optional.of(AppActivation.listen(socket.get(), linux.get()::hear));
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
        List<String> command = new ArrayList<>(List.of("systemctl"));
        command.addAll(manager);
        command.addAll(arguments);
        try {
            Process running = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (running.waitFor() != 0) {
                throw new BackgroundPort.Unreachable(String.join(" ", command) + " failed with " + running.exitValue());
            }
        } catch (IOException unstarted) {
            throw new BackgroundPort.Unreachable("systemctl could not be started: " + unstarted.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BackgroundPort.Unreachable(String.join(" ", command) + " was interrupted");
        }
    }
}
