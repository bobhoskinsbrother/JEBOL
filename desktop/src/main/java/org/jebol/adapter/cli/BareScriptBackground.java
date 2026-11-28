package org.jebol.adapter.cli;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.Scheduled;

import java.util.List;
import java.util.Optional;

final class BareScriptBackground implements BackgroundPort {

    private static final String NO_IDENTITY =
            "a scheduled-job or an alarm needs a packaged app's identity, and a bare script has none";

    @Override
    public void keepRunning(String purpose) {
    }

    @Override
    public void stopKeepingRunning() {
    }

    @Override
    public Scheduled schedule(Firing firing) {
        throw new Unreachable(NO_IDENTITY);
    }

    @Override
    public boolean cancel(String name) {
        throw new Unreachable(NO_IDENTITY);
    }

    @Override
    public List<Scheduled> listScheduled() {
        throw new Unreachable(NO_IDENTITY);
    }

    @Override
    public Optional<Fired> takeFired() {
        return Optional.empty();
    }
}
