package org.jebol.ios;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

final class IosNotifications implements NotificationPort {

    private final NativeQuestions questions;
    private final NotificationHub hub;

    IosNotifications(NativeQuestions questions, NotificationHub hub) {
        this.questions = questions;
        this.hub = hub;
    }

    @Override
    public void show(Notification notification) {
        String asked = notification.key() + "\n" + notification.title() + "\n" + notification.body().orElse("");
        NativeQuestions.Answer answer = questions.ask(NativeQuestions.NOTIFY, asked)
                .orElseThrow(() -> new Unreachable("no app is on screen to ask the user to allow notifications"));
        switch (answer.status()) {
            case GIVEN -> { }
            case NOTHING -> throw new RefusedByUser();
            case REFUSED -> throw new Unreachable(answer.text());
            case TIMED_OUT -> throw new Unreachable("the host did not show the notification in time");
        }
    }

    @Override
    public void takeBack(String key) {
        questions.ask(NativeQuestions.TAKE_BACK_NOTIFICATION, key);
    }

    @Override
    public void hear(NotificationAnswers answers) {
        hub.hear(answers);
    }
}
