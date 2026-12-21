package org.jebol.adapter.host;

import org.jebol.adapter.host.WakeScheduler.Repeat;
import org.jebol.application.Firings;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.jebol.domain.value.Lists;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class WokenBackground implements BackgroundPort {

    private static final String SCHEDULE = "scheduled-firings.txt";
    private static final String LAST_FIRED = "last-fired.txt";
    private static final String SEPARATOR = "\t";

    private final KeptFirings kept;
    private final Path lastFired;
    private final Firings firings;
    private final WakeScheduler scheduler;
    private final Supplier<LocalDateTime> now;
    private final Map<String, Firing> heardOneOffs = new ConcurrentHashMap<>();

    public WokenBackground(Path folder, Firings firings, WakeScheduler scheduler, Supplier<LocalDateTime> now) {
        this.kept = new KeptFirings(folder.resolve(SCHEDULE));
        this.lastFired = folder.resolve(LAST_FIRED);
        this.firings = firings;
        this.scheduler = scheduler;
        this.now = now;
    }

    @Override
    public void keepRunning(String purpose) {
        if (!scheduler.keepRunning(purpose)) {
            throw new Unreachable("this system cannot keep a script running while its app is off screen");
        }
    }

    @Override
    public void stopKeepingRunning() {
        scheduler.stopKeepingRunning();
    }

    @Override
    public synchronized Scheduled schedule(Firing firing) {
        if (firing.kind() == Firing.Kind.JOB) {
            kept.keep(firing);
            recordFiring(firing.name(), now.get());
            requestNextWake();
        } else {
            scheduler.cancelNotification(firing.name());
            scheduler.scheduleNotification(firing.name(), firing.timing().nextFiringAfter(now.get()),
                    toRepeat(firing.timing()));
            kept.keep(firing);
        }
        return new Scheduled(firing, false);
    }

    @Override
    public synchronized boolean cancel(String name) {
        Optional<Firing> found = kept.find(name);
        if (found.isEmpty() || !kept.forget(name)) {
            return false;
        }
        if (found.get().kind() == Firing.Kind.JOB) {
            forgetFiring(name);
            requestNextWake();
        } else {
            scheduler.cancelNotification(name);
        }
        return true;
    }

    @Override
    public List<Scheduled> listScheduled() {
        return kept.read().stream().map(firing -> new Scheduled(firing, false)).collect(Lists.snapshot());
    }

    @Override
    public Optional<Fired> takeFired() {
        return firings.takeFired();
    }

    @Override
    public Optional<String> scriptOf(Fired heard) {
        return Optional.ofNullable(heardOneOffs.get(heard.name())).map(Firing::script)
                .or(() -> BackgroundPort.super.scriptOf(heard));
    }

    public synchronized List<Fired> fireDueJobs() {
        LocalDateTime moment = now.get();
        Map<String, LocalDateTime> fired = readLastFired();
        List<Fired> due = new ArrayList<>();
        for (Firing job : jobs()) {
            if (!nextDue(job, fired).isAfter(moment)) {
                due.add(new Fired(Firing.Kind.JOB, job.name()));
                fired.put(job.name(), moment);
            }
        }
        writeLastFired(fired);
        requestNextWake();
        return due;
    }

    public synchronized Fired hearAlarm(String name) {
        kept.find(name).filter(firing -> firing.timing().isOneOff()).ifPresent(firing -> {
            heardOneOffs.put(name, firing);
            kept.forget(name);
        });
        return new Fired(Firing.Kind.ALARM, name);
    }

    private void requestNextWake() {
        Map<String, LocalDateTime> fired = readLastFired();
        jobs().stream()
                .map(job -> nextDue(job, fired))
                .min(LocalDateTime::compareTo)
                .ifPresentOrElse(scheduler::wakeAt, scheduler::stopWaking);
    }

    private List<Firing> jobs() {
        return kept.read().stream().filter(firing -> firing.kind() == Firing.Kind.JOB).collect(Lists.snapshot());
    }

    private LocalDateTime nextDue(Firing job, Map<String, LocalDateTime> fired) {
        LocalDateTime last = fired.getOrDefault(job.name(), now.get());
        return job.timing().nextFiringAfter(last);
    }

    private static Repeat toRepeat(Timing timing) {
        if (timing instanceof Timing.EveryDayAt daily) {
            return daily.weekday().isPresent() ? Repeat.WEEKLY : Repeat.DAILY;
        }
        return Repeat.NEVER;
    }

    private void recordFiring(String name, LocalDateTime moment) {
        Map<String, LocalDateTime> fired = readLastFired();
        fired.put(name, moment);
        writeLastFired(fired);
    }

    private void forgetFiring(String name) {
        Map<String, LocalDateTime> fired = readLastFired();
        fired.remove(name);
        writeLastFired(fired);
    }

    private Map<String, LocalDateTime> readLastFired() {
        Map<String, LocalDateTime> fired = new LinkedHashMap<>();
        if (!Files.exists(lastFired)) {
            return fired;
        }
        try {
            for (String line : Files.readAllLines(lastFired, StandardCharsets.UTF_8)) {
                int split = line.lastIndexOf(SEPARATOR);
                if (split > 0) {
                    fired.put(line.substring(0, split), LocalDateTime.parse(line.substring(split + 1)));
                }
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return fired;
    }

    private void writeLastFired(Map<String, LocalDateTime> fired) {
        List<String> lines = new ArrayList<>();
        fired.forEach((name, moment) -> lines.add(name + SEPARATOR + moment));
        try {
            Files.write(lastFired, lines, StandardCharsets.UTF_8);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }
}
