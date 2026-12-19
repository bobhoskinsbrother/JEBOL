package org.jebol.ios;

import org.jebol.adapter.host.WakeScheduler;
import org.jebol.domain.host.BackgroundPort;

import java.time.LocalDateTime;

final class IosWakeScheduler implements WakeScheduler {

    @Override
    public void wakeAt(LocalDateTime moment) {
        NativeBridge.wakeAt(toFields(moment));
    }

    @Override
    public void stopWaking() {
        NativeBridge.stopWaking();
    }

    @Override
    public void scheduleNotification(String name, LocalDateTime first, Repeat repeat) {
        if (!NativeBridge.scheduleNotification(name, toFields(first), repeat.ordinal())) {
            throw new BackgroundPort.Unreachable("iOS refused the alarm " + name);
        }
    }

    @Override
    public void cancelNotification(String name) {
        NativeBridge.cancelNotification(name);
    }

    @Override
    public boolean keepRunning(String purpose) {
        return NativeBridge.keepRunning(purpose);
    }

    @Override
    public void stopKeepingRunning() {
        NativeBridge.stopKeepingRunning();
    }

    private static int[] toFields(LocalDateTime moment) {
        return new int[] {moment.getYear(), moment.getMonthValue(), moment.getDayOfMonth(),
                moment.getHour(), moment.getMinute(), moment.getSecond()};
    }
}
