package org.jebol.ios;

import org.jebol.adapter.host.WokenBackground;
import org.jebol.application.Firings;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;

final class BridgeFirings {

    private final Firings firings = new Firings();
    private final Path folder;
    private final BiFunction<BridgeFirings, BackgroundPort, HeadlessRun> headless;
    private WokenBackground woken;

    BridgeFirings(Path root, BiFunction<BridgeFirings, BackgroundPort, HeadlessRun> headless) {
        this.folder = root.resolveSibling(root.getFileName() + "-background");
        this.headless = headless;
    }

    BackgroundPort background() {
        if (woken == null && NativeBridge.canWake()) {
            createFolder();
            woken = new WokenBackground(folder, firings, new IosWakeScheduler(), LocalDateTime::now);
        }
        return woken == null ? BackgroundPort.none() : woken;
    }

    void registerRunningApp() {
        firings.registerRunningApp();
    }

    void unregisterRunningApp() {
        firings.unregisterRunningApp();
    }

    void hear() {
        boolean heard = false;
        for (Optional<NativeBridge.Arrival> arrival; (arrival = NativeBridge.nextFiring()).isPresent();) {
            heard = true;
            if (background() instanceof WokenBackground background) {
                toFired(background, arrival.get()).forEach(fired -> dispatch(background, fired));
            }
        }
        if (heard) {
            NativeBridge.reportFiringsHandled();
        }
    }

    private static List<Fired> toFired(WokenBackground background, NativeBridge.Arrival arrival) {
        return arrival.isAlarm() ? List.of(background.hearAlarm(arrival.name())) : background.fireDueJobs();
    }

    private void dispatch(WokenBackground background, Fired fired) {
        HeadlessRun[] started = new HeadlessRun[1];
        try {
            firings.dispatch(fired, background, () -> {
                firings.registerRunningApp();
                started[0] = headless.apply(this, background);
                return started[0].interpreter();
            });
        } finally {
            if (started[0] != null) {
                started[0].close();
                firings.unregisterRunningApp();
            }
        }
    }

    private void createFolder() {
        try {
            Files.createDirectories(folder);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }
}
