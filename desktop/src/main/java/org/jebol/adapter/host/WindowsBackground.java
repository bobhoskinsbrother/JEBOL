package org.jebol.adapter.host;

import org.jebol.domain.host.BackgroundPort;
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

public final class WindowsBackground extends KeptBackground {

    private static final String KEPT = "jebol-scheduled.txt";
    private static final String BYTE_ORDER_MARK = "﻿";

    public WindowsBackground(ScheduledTasks tasks, Path folder, Consumer<List<String>> schtasks,
                             TrayPresence tray, KeepAwake awake, Clock clock) {
        super(new KeptFirings(folder.resolve(KEPT)), new Registrar() {

            @Override
            public void register(Firing firing, LocalDateTime now) {
                Path xml = folder.resolve("jebol-task-" + firing.name() + ".xml");
                try {
                    Files.createDirectories(folder);
                    Files.write(xml, (BYTE_ORDER_MARK + tasks.taskXmlFor(firing, now))
                            .getBytes(StandardCharsets.UTF_16LE));
                    boolean ignoredReplaced = deleteAnyTaskNamed(firing.name());
                    schtasks.accept(List.of("/Create", "/TN", tasks.taskName(firing.name()), "/XML", xml.toString(), "/F"));
                    Files.deleteIfExists(xml);
                } catch (IOException unwritten) {
                    throw new UncheckedIOException(unwritten);
                }
            }

            @Override
            public void unregister(String name) {
                schtasks.accept(List.of("/Delete", "/TN", tasks.taskName(name), "/F"));
            }

            private boolean deleteAnyTaskNamed(String name) {
                try {
                    unregister(name);
                    return true;
                } catch (BackgroundPort.Unreachable noTaskToReplace) {
                    return false;
                }
            }
        }, tray, awake, clock);
    }
}
