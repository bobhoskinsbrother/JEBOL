package org.jebol.adapter.host;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class LinuxBackground implements DesktopBackground {

    private static final String TIMER = ".timer";
    private static final String SERVICE = ".service";
    private static final String KIND_KEY = "X-Jebol-Kind";
    private static final String TIMING_KEY = "X-Jebol-Timing";
    private static final String SCRIPT_KEY = "X-Jebol-Script";

    private final SystemdTimers timers;
    private final Path units;
    private final Consumer<List<String>> systemctl;
    private final TrayPresence tray;
    private final Clock clock;
    private final ConcurrentLinkedQueue<Fired> fired = new ConcurrentLinkedQueue<>();
    private final Map<String, Firing> heardOneOffs = new ConcurrentHashMap<>();
    private final boolean waitsForFirings;

    public LinuxBackground(SystemdTimers timers, Path units, Consumer<List<String>> systemctl,
                           TrayPresence tray, Clock clock) {
        this(timers, units, systemctl, tray, clock, false);
    }

    public LinuxBackground(SystemdTimers timers, Path units, Consumer<List<String>> systemctl,
                           TrayPresence tray, Clock clock, boolean waitsForFirings) {
        this.waitsForFirings = waitsForFirings;
        this.timers = timers;
        this.units = units;
        this.systemctl = systemctl;
        this.tray = tray;
        this.clock = clock;
    }

    @Override
    public Optional<Firing> find(String name) {
        return readTimer(name).map(Scheduled::firing);
    }

    @Override
    public void hear(Fired heard) {
        if (heard.kind() == Firing.Kind.ALARM) {
            readTimer(heard.name())
                    .map(Scheduled::firing)
                    .filter(firing -> firing.timing().isOneOff())
                    .ifPresent(oneOff -> {
                        heardOneOffs.put(oneOff.name(), oneOff);
                        cancel(heard.name());
                    });
        }
        fired.add(heard);
    }

    @Override
    public Optional<String> scriptOf(Fired heard) {
        return Optional.ofNullable(heardOneOffs.get(heard.name())).map(Firing::script)
                .or(() -> DesktopBackground.super.scriptOf(heard));
    }

    @Override
    public void keepRunning(String purpose) {
        tray.show(purpose);
    }

    @Override
    public void stopKeepingRunning() {
        tray.hide();
    }

    @Override
    public Scheduled schedule(Firing firing) {
        String unit = timers.unitName(firing.name());
        write(units.resolve(unit + SERVICE), timers.serviceFor(firing));
        write(units.resolve(unit + TIMER), timers.timerFor(firing, LocalDateTime.now(clock)));
        systemctl.accept(List.of("daemon-reload"));
        systemctl.accept(List.of("enable", unit + TIMER));
        systemctl.accept(List.of("restart", unit + TIMER));
        return new Scheduled(firing, true);
    }

    @Override
    public boolean cancel(String name) {
        String unit = timers.unitName(name);
        Path timer = units.resolve(unit + TIMER);
        if (!Files.exists(timer)) {
            return false;
        }
        systemctl.accept(List.of("disable", "--now", unit + TIMER));
        delete(timer);
        delete(units.resolve(unit + SERVICE));
        systemctl.accept(List.of("daemon-reload"));
        return true;
    }

    @Override
    public List<Scheduled> listScheduled() {
        String prefix = timers.unitName("");
        if (!Files.isDirectory(units)) {
            return List.of();
        }
        try (Stream<Path> listed = Files.list(units)) {
            List<Scheduled> scheduled = new ArrayList<>();
            listed.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(prefix) && name.endsWith(TIMER))
                    .sorted()
                    .forEach(name -> readTimer(name.substring(prefix.length(), name.length() - TIMER.length()))
                            .ifPresent(scheduled::add));
            return scheduled;
        } catch (IOException unlisted) {
            throw new UncheckedIOException(unlisted);
        }
    }

    @Override
    public Optional<Fired> takeFired() {
        return Optional.ofNullable(fired.poll());
    }

    @Override
    public boolean canStillFire() {
        return waitsForFirings && (!fired.isEmpty() || !listScheduled().isEmpty());
    }

    private Optional<Scheduled> readTimer(String name) {
        Path timer = units.resolve(timers.unitName(name) + TIMER);
        if (!Files.exists(timer)) {
            return Optional.empty();
        }
        try {
            Map<String, String> keys = Files.readAllLines(timer, StandardCharsets.UTF_8).stream()
                    .filter(line -> line.startsWith("X-Jebol-") && line.contains("="))
                    .collect(Collectors.toMap(line -> line.substring(0, line.indexOf('=')),
                            line -> line.substring(line.indexOf('=') + 1)));
            return Optional.of(new Scheduled(new Firing(Firing.Kind.valueOf(keys.get(KIND_KEY)), name,
                    Timing.read(keys.get(TIMING_KEY)), keys.get(SCRIPT_KEY)), true));
        } catch (IOException unread) {
            throw new UncheckedIOException(unread);
        }
    }

    private static void write(Path path, String text) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, text, StandardCharsets.UTF_8);
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    private static void delete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException undeleted) {
            throw new UncheckedIOException(undeleted);
        }
    }
}
