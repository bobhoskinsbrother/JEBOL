package org.jebol.adapter.host;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

public final class MacBackground extends KeptBackground {

    private final LaunchdRegistrar launchd;
    private final Clock clock;

    public MacBackground(LaunchdAgents agents, Path agentsFolder, Path keptFile, Consumer<List<String>> launchctl,
                         TrayPresence tray, KeepAwake awake, Clock clock) {
        this(new LaunchdRegistrar(agents, agentsFolder, keptFile.resolveSibling(keptFile.getFileName() + ".due"),
                launchctl), keptFile, tray, awake, clock);
    }

    private MacBackground(LaunchdRegistrar launchd, Path keptFile, TrayPresence tray, KeepAwake awake, Clock clock) {
        super(new KeptFirings(keptFile), launchd, tray, awake, clock);
        this.launchd = launchd;
        this.clock = clock;
    }

    @Override
    public boolean rearmIfEarly(Fired fired) {
        if (fired.kind() != Firing.Kind.ALARM) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        Optional<LocalDateTime> due = launchd.dueTime(fired.name()).filter(time -> now.plusSeconds(1).isBefore(time));
        Optional<Firing> firing = find(fired.name());
        if (due.isEmpty() || firing.isEmpty()) {
            return false;
        }
        launchd.load(firing.get(), launchd.agents.plistFiringAt(firing.get(), now, due.get()));
        return true;
    }

    private static final class LaunchdRegistrar implements Registrar {

        private static final String PLIST = ".plist";
        private static final String SEPARATOR = "\t";

        private final LaunchdAgents agents;
        private final Path agentsFolder;
        private final Path dueFile;
        private final Consumer<List<String>> launchctl;

        private LaunchdRegistrar(LaunchdAgents agents, Path agentsFolder, Path dueFile,
                                 Consumer<List<String>> launchctl) {
            this.agents = agents;
            this.agentsFolder = agentsFolder;
            this.dueFile = dueFile;
            this.launchctl = launchctl;
        }

        @Override
        public void register(Firing firing, LocalDateTime now) {
            Map<String, LocalDateTime> due = readDueTimes();
            if (firing.timing().isOneOff()) {
                due.put(firing.name(), firing.timing().nextFiringAfter(now));
            } else {
                due.remove(firing.name());
            }
            writeDueTimes(due);
            load(firing, agents.plistFor(firing, now));
        }

        @Override
        public void unregister(String name) {
            Path plist = plistOf(name);
            launchctl.accept(List.of("unload", "-w", plist.toString()));
            try {
                Files.deleteIfExists(plist);
            } catch (IOException undeleted) {
                throw new UncheckedIOException(undeleted);
            }
            Map<String, LocalDateTime> due = readDueTimes();
            due.remove(name);
            writeDueTimes(due);
        }

        private void load(Firing firing, String plistText) {
            Path plist = plistOf(firing.name());
            try {
                Files.createDirectories(agentsFolder);
                if (Files.exists(plist)) {
                    launchctl.accept(List.of("unload", plist.toString()));
                }
                Files.writeString(plist, plistText, StandardCharsets.UTF_8);
            } catch (IOException unwritten) {
                throw new UncheckedIOException(unwritten);
            }
            launchctl.accept(List.of("load", "-w", plist.toString()));
        }

        private Optional<LocalDateTime> dueTime(String name) {
            return Optional.ofNullable(readDueTimes().get(name));
        }

        private Path plistOf(String name) {
            return agentsFolder.resolve(agents.label(name) + PLIST);
        }

        private Map<String, LocalDateTime> readDueTimes() {
            Map<String, LocalDateTime> due = new LinkedHashMap<>();
            if (!Files.exists(dueFile)) {
                return due;
            }
            try {
                for (String line : Files.readAllLines(dueFile, StandardCharsets.UTF_8)) {
                    String[] parts = line.split(SEPARATOR, 2);
                    if (parts.length == 2) {
                        due.put(parts[0], LocalDateTime.parse(parts[1]));
                    }
                }
            } catch (IOException unread) {
                throw new UncheckedIOException(unread);
            }
            return due;
        }

        private void writeDueTimes(Map<String, LocalDateTime> due) {
            List<String> lines = due.entrySet().stream()
                    .map(entry -> entry.getKey() + SEPARATOR + entry.getValue()).toList();
            try {
                Files.createDirectories(dueFile.toAbsolutePath().getParent());
                Files.write(dueFile, lines, StandardCharsets.UTF_8);
            } catch (IOException unwritten) {
                throw new UncheckedIOException(unwritten);
            }
        }
    }
}
