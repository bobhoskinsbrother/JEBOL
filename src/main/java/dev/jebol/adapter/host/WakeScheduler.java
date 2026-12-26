package dev.jebol.adapter.host;

import java.time.LocalDateTime;

public interface WakeScheduler {

    enum Repeat {
        NEVER,
        DAILY,
        WEEKLY
    }

    void wakeAt(LocalDateTime earliest);

    void stopWaking();

    void scheduleNotification(String name, LocalDateTime first, Repeat repeat);

    void cancelNotification(String name);

    boolean keepRunning(String purpose);

    void stopKeepingRunning();
}
