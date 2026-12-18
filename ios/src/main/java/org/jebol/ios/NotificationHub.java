package org.jebol.ios;

import org.jebol.domain.host.NotificationAnswers;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class NotificationHub {

    private final List<String> clicksBeforeHearing = new ArrayList<>();
    private Optional<NotificationAnswers> hearer = Optional.empty();

    void clicked(String key) {
        hearer.ifPresentOrElse(answers -> answers.clicked(key), () -> clicksBeforeHearing.add(key));
    }

    void dismissed(String key) {
        hearer.ifPresent(answers -> answers.dismissed(key));
    }

    void hear(NotificationAnswers answers) {
        hearer = Optional.of(answers);
        List<String> held = List.copyOf(clicksBeforeHearing);
        clicksBeforeHearing.clear();
        held.forEach(answers::clicked);
    }

    void stopHearing() {
        hearer = Optional.empty();
    }
}
