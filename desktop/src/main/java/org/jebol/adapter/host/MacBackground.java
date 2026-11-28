package org.jebol.adapter.host;

import org.jebol.domain.host.Firing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;

public final class MacBackground extends KeptBackground {

    private static final String PLIST = ".plist";

    public MacBackground(LaunchdAgents agents, Path agentsFolder, Path keptFile, Consumer<List<String>> launchctl,
                         TrayPresence tray, KeepAwake awake, Clock clock) {
        super(new KeptFirings(keptFile), new Registrar() {

            @Override
            public void register(Firing firing, LocalDateTime now) {
                Path plist = agentsFolder.resolve(agents.label(firing.name()) + PLIST);
                try {
                    Files.createDirectories(agentsFolder);
                    if (Files.exists(plist)) {
                        launchctl.accept(List.of("unload", plist.toString()));
                    }
                    Files.writeString(plist, agents.plistFor(firing, now), StandardCharsets.UTF_8);
                } catch (IOException unwritten) {
                    throw new UncheckedIOException(unwritten);
                }
                launchctl.accept(List.of("load", "-w", plist.toString()));
            }

            @Override
            public void unregister(String name) {
                Path plist = agentsFolder.resolve(agents.label(name) + PLIST);
                launchctl.accept(List.of("unload", "-w", plist.toString()));
                try {
                    Files.deleteIfExists(plist);
                } catch (IOException undeleted) {
                    throw new UncheckedIOException(undeleted);
                }
            }
        }, tray, awake, clock);
    }
}
