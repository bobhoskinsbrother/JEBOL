package org.jebol.adapter.web;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class WebBackground implements BackgroundPort {

    private static final String NO_FOREGROUND_SERVICE = "a page cannot keep running off screen";
    private static final String NO_ALARM = "a page cannot set an alarm";

    private final PageRoundTrip page;
    private final ConcurrentLinkedQueue<Fired> fired = new ConcurrentLinkedQueue<>();

    public WebBackground(PageRoundTrip page) {
        this.page = page;
    }

    public void hear(Fired heard) {
        fired.add(heard);
    }

    @Override
    public void keepRunning(String purpose) {
        throw new Unreachable(NO_FOREGROUND_SERVICE);
    }

    @Override
    public void stopKeepingRunning() {
        throw new Unreachable(NO_FOREGROUND_SERVICE);
    }

    @Override
    public Scheduled schedule(Firing firing) {
        if (!(firing.timing() instanceof Timing.Every every)) {
            throw new Unreachable(NO_ALARM);
        }
        PageAnswer answer = page.ask(new PageAsk("schedule", false)
                .with("name", firing.name())
                .with("timing", Timing.write(firing.timing()))
                .with("script", firing.script())
                .with("interval", String.valueOf(every.unit().times(every.count()).toMillis())));
        requireNotRefused(answer);
        return new Scheduled(firing, true);
    }

    @Override
    public boolean cancel(String name) {
        PageAnswer answer = page.ask(new PageAsk("cancel-scheduled", false).with("name", name));
        requireNotRefused(answer);
        return answer.isGiven();
    }

    @Override
    public List<Scheduled> listScheduled() {
        PageAnswer answer = page.ask(new PageAsk("list-scheduled", false));
        requireNotRefused(answer);
        return answer.listed("scheduled").stream()
                .map(each -> new Scheduled(new Firing(Firing.Kind.JOB, each.text("name").orElse(""),
                        Timing.read(each.text("timing").orElse("")), each.text("script").orElse("")), true))
                .toList();
    }

    @Override
    public Optional<Fired> takeFired() {
        Fired next = fired.poll();
        while (next != null && !isStillToRun(next)) {
            next = fired.poll();
        }
        return Optional.ofNullable(next);
    }

    @Override
    public void finish(Fired done) {
        page.ask(new PageAsk("finish-job", false).with("name", done.name()));
    }

    private boolean isStillToRun(Fired heard) {
        return heard.startedTheApp() || page.ask(new PageAsk("take-job", false).with("name", heard.name())).isGiven();
    }

    private static void requireNotRefused(PageAnswer answer) {
        if (answer.isRefused()) {
            throw new Unreachable(answer.why());
        }
    }
}
