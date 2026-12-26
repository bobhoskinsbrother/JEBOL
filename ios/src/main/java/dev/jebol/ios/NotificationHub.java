package dev.jebol.ios;

import dev.jebol.domain.host.NotificationAnswers;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

final class NotificationHub {

    private final List<Consumer<NotificationAnswers>> answersBeforeHearing = new ArrayList<>();
    private Optional<NotificationAnswers> hearer = Optional.empty();

    void clicked(String key) {
        answer(answers -> answers.clicked(key));
    }

    void dismissed(String key) {
        answer(answers -> answers.dismissed(key));
    }

    void hear(NotificationAnswers answers) {
        hearer = Optional.of(answers);
        List<Consumer<NotificationAnswers>> held = List.copyOf(answersBeforeHearing);
        answersBeforeHearing.clear();
        held.forEach(answer -> answer.accept(answers));
    }

    void stopHearing() {
        hearer = Optional.empty();
    }

    private void answer(Consumer<NotificationAnswers> answer) {
        hearer.ifPresentOrElse(answer, () -> answersBeforeHearing.add(answer));
    }
}
