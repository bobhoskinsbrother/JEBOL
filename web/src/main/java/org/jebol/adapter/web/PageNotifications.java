package org.jebol.adapter.web;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class PageNotifications implements NotificationPort {

    private static final String CLICKED = "clicked";
    private static final String DISMISSED = "dismissed";

    private final PageRoundTrip page;
    private final List<String> clicksBeforeHearing = new ArrayList<>();
    private Optional<NotificationAnswers> hearer = Optional.empty();

    public PageNotifications(PageRoundTrip page) {
        this.page = page;
    }

    @Override
    public void show(Notification notification) {
        PageAsk asked = new PageAsk("notification-show", false)
                .with("key", notification.key())
                .with("title", notification.title());
        PageAnswer answer = page.ask(notification.body().map(body -> asked.with("body", body)).orElse(asked));
        if (answer.isDeclined()) {
            throw new RefusedByUser();
        }
        requireNotRefused(answer);
    }

    @Override
    public void takeBack(String key) {
        requireNotRefused(page.ask(new PageAsk("notification-close", false).with("key", key)));
    }

    @Override
    public void hear(NotificationAnswers answers) {
        hearer = Optional.of(answers);
        List<String> held = List.copyOf(clicksBeforeHearing);
        clicksBeforeHearing.clear();
        held.forEach(answers::clicked);
    }

    void take(PageEvent said) {
        Optional<String> key = said.readNotificationKey();
        Optional<String> answer = said.readNotificationAnswer();
        if (key.isEmpty() || answer.isEmpty()) {
            return;
        }
        if (answer.get().equals(CLICKED)) {
            hearer.ifPresentOrElse(heard -> heard.clicked(key.get()), () -> clicksBeforeHearing.add(key.get()));
        } else if (answer.get().equals(DISMISSED)) {
            hearer.ifPresent(heard -> heard.dismissed(key.get()));
        }
    }

    private static void requireNotRefused(PageAnswer answer) {
        if (answer.isRefused()) {
            throw new Unreachable(answer.why());
        }
    }
}
