package org.jebol.adapter.web;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageNotificationsTest {

    private final AScriptedPage page = new AScriptedPage();
    private final PageNotifications notifications = new PageNotifications(page);

    private static final class Heard implements NotificationAnswers {

        private final List<String> answers = new ArrayList<>();

        @Override
        public void clicked(String key) {
            answers.add("clicked " + key);
        }

        @Override
        public void dismissed(String key) {
            answers.add("dismissed " + key);
        }
    }

    @Test
    @DisplayName("showing asks the page with the key, the title and the body")
    void shows() {
        page.answering("""
                {"ask":1,"answer":"given"}""");

        notifications.show(new Notification(Notification.keyForTag("inbox"), "New message", Optional.of("From Ada")));

        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":1,"kind":"notification-show","gesture":false,"key":"tinbox","title":"New message","body":"From Ada"}""");
    }

    @Test
    @DisplayName("a title alone sends no body")
    void titleAlone() {
        page.answering("""
                {"ask":1,"answer":"given"}""");

        notifications.show(new Notification(Notification.keyForTag("a"), "Backup", Optional.empty()));

        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":1,"kind":"notification-show","gesture":false,"key":"ta","title":"Backup"}""");
    }

    @Test
    @DisplayName("the user saying no is the user's refusal")
    void declined() {
        page.answering("""
                {"ask":1,"answer":"declined"}""");

        assertThatThrownBy(() -> notifications.show(
                new Notification(Notification.keyForTag("a"), "Backup", Optional.empty())))
                .isInstanceOf(NotificationPort.RefusedByUser.class);
    }

    @Test
    @DisplayName("a browser that cannot show one is unreachable, saying why")
    void refused() {
        page.answering("""
                {"ask":1,"answer":"refused","why":"this browser has no notifications"}""");

        assertThatThrownBy(() -> notifications.show(
                new Notification(Notification.keyForTag("a"), "Backup", Optional.empty())))
                .isInstanceOf(NotificationPort.Unreachable.class)
                .hasMessage("this browser has no notifications");
    }

    @Test
    @DisplayName("taking one back asks the page to close it by its key")
    void takesBack() {
        page.answering("""
                {"ask":1,"answer":"given"}""");

        notifications.takeBack(Notification.keyForTag("inbox"));

        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":1,"kind":"notification-close","gesture":false,"key":"tinbox"}""");
    }

    @Test
    @DisplayName("a click and a dismissal the page passes on are heard, by the key")
    void hears() {
        Heard heard = new Heard();
        notifications.hear(heard);

        notifications.take(new PageEvent("""
                {"type":"notification","answer":"clicked","key":"tinbox"}"""));
        notifications.take(new PageEvent("""
                {"type":"notification","answer":"dismissed","key":"tother"}"""));

        assertThat(heard.answers).containsExactly("clicked tinbox", "dismissed tother");
    }

    @Test
    @DisplayName("a click before anything hears is held for the hearer, and a dismissal is not")
    void holdsAClick() {
        notifications.take(new PageEvent("""
                {"type":"notification","answer":"dismissed","key":"ta"}"""));
        notifications.take(new PageEvent("""
                {"type":"notification","answer":"clicked","key":"tb"}"""));
        Heard heard = new Heard();
        notifications.hear(heard);

        assertThat(heard.answers).containsExactly("clicked tb");
    }

    @Test
    @DisplayName("a page event is a notification's answer only when it says so and names a key")
    void recognises() {
        assertThat(new PageEvent("""
                {"type":"notification","answer":"clicked","key":"ta"}""").isNotificationAnswer()).isTrue();
        assertThat(new PageEvent("""
                {"type":"fired","kind":"job","name":"sync"}""").isNotificationAnswer()).isFalse();
        Heard heard = new Heard();
        notifications.hear(heard);
        notifications.take(new PageEvent("""
                {"type":"notification","answer":"clicked"}"""));
        notifications.take(new PageEvent("""
                {"type":"notification","answer":"waved","key":"ta"}"""));
        assertThat(heard.answers).isEmpty();
    }
}
