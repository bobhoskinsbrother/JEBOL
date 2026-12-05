package org.jebol.adapter.host;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class KeptBackground implements DesktopBackground {

    public interface Registrar {

        void register(Firing firing, LocalDateTime now);

        void unregister(String name);
    }

    private final KeptFirings kept;
    private final Registrar registrar;
    private final TrayPresence tray;
    private final KeepAwake awake;
    private final Clock clock;
    private final ConcurrentLinkedQueue<Fired> fired = new ConcurrentLinkedQueue<>();
    private final Map<String, Firing> heardOneOffs = new ConcurrentHashMap<>();

    public KeptBackground(KeptFirings kept, Registrar registrar, TrayPresence tray, KeepAwake awake, Clock clock) {
        this.kept = kept;
        this.registrar = registrar;
        this.tray = tray;
        this.awake = awake;
        this.clock = clock;
    }

    @Override
    public void hear(Fired heard) {
        if (heard.kind() == Firing.Kind.ALARM) {
            kept.find(heard.name()).filter(firing -> firing.timing().isOneOff()).ifPresent(oneOff -> {
                heardOneOffs.put(oneOff.name(), oneOff);
                cancelWithoutStoppingFiring(heard.name());
            });
        }
        fired.add(heard);
    }

    private void cancelWithoutStoppingFiring(String name) {
        try {
            cancel(name);
        } catch (BackgroundPort.Unreachable systemKeepsSpentTask) {
            kept.forget(name);
        }
    }

    @Override
    public Optional<String> scriptOf(Fired heard) {
        return Optional.ofNullable(heardOneOffs.get(heard.name())).map(Firing::script)
                .or(() -> DesktopBackground.super.scriptOf(heard));
    }

    @Override
    public void keepRunning(String purpose) {
        tray.show(purpose);
        awake.hold();
    }

    @Override
    public void stopKeepingRunning() {
        tray.hide();
        awake.release();
    }

    @Override
    public Scheduled schedule(Firing firing) {
        registrar.register(firing, LocalDateTime.now(clock));
        kept.keep(firing);
        return new Scheduled(firing, true);
    }

    @Override
    public boolean cancel(String name) {
        if (!kept.forget(name)) {
            return false;
        }
        registrar.unregister(name);
        return true;
    }

    @Override
    public List<Scheduled> listScheduled() {
        return kept.read().stream().map(firing -> new Scheduled(firing, true)).toList();
    }

    @Override
    public Optional<Fired> takeFired() {
        return Optional.ofNullable(fired.poll());
    }

    @Override
    public Optional<Firing> find(String name) {
        return kept.find(name);
    }
}
