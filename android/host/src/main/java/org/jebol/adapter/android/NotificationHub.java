package org.jebol.adapter.android;

import org.jebol.domain.host.NotificationAnswers;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class NotificationHub {

    private static final List<String> CLICKS_BEFORE_HEARING = new ArrayList<>();
    private static Optional<NotificationAnswers> hearer = Optional.empty();

    private NotificationHub() {
    }

    public static void clicked(String key) {
        Optional<NotificationAnswers> answers;
        synchronized (NotificationHub.class) {
            answers = hearer;
            if (answers.isEmpty()) {
                CLICKS_BEFORE_HEARING.add(key);
            }
        }
        answers.ifPresent(heard -> heard.clicked(key));
    }

    public static void dismissed(String key) {
        Optional<NotificationAnswers> answers;
        synchronized (NotificationHub.class) {
            answers = hearer;
        }
        answers.ifPresent(heard -> heard.dismissed(key));
    }

    static void hear(NotificationAnswers answers) {
        List<String> held;
        synchronized (NotificationHub.class) {
            hearer = Optional.of(answers);
            held = List.copyOf(CLICKS_BEFORE_HEARING);
            CLICKS_BEFORE_HEARING.clear();
        }
        held.forEach(answers::clicked);
    }

    public static synchronized void stopHearing() {
        hearer = Optional.empty();
    }
}
