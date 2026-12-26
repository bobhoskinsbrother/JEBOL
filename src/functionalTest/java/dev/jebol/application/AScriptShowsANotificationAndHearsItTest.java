package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.Notification;
import dev.jebol.domain.host.NotificationAnswers;
import dev.jebol.domain.host.NotificationPort;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.value.Lists;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptShowsANotificationAndHearsItTest {

    private static final class ARecordingPlatform implements NotificationPort {

        private final List<Notification> shown = new ArrayList<>();
        private final List<String> takenBack = new ArrayList<>();
        private final List<String> clickedBeforeHearing = new ArrayList<>();
        private Optional<NotificationAnswers> answers = Optional.empty();
        private Optional<RuntimeException> refusal = Optional.empty();

        @Override
        public void show(Notification notification) {
            refusal.ifPresent(refused -> {
                throw refused;
            });
            shown.add(notification);
        }

        @Override
        public void takeBack(String key) {
            takenBack.add(key);
        }

        @Override
        public void hear(NotificationAnswers heard) {
            answers = Optional.of(heard);
            clickedBeforeHearing.forEach(heard::clicked);
            clickedBeforeHearing.clear();
        }

        private void click(String key) {
            answers.ifPresentOrElse(heard -> heard.clicked(key), () -> clickedBeforeHearing.add(key));
        }

        private void dismiss(String key) {
            answers.orElseThrow().dismissed(key);
        }

        private String keyShownAt(int index) {
            return shown.get(index).key();
        }
    }

    private static Interpreter grantedOn(NotificationPort platform) {
        return Interpreter.createOn(AnInterpreter.standardPorts().withNotifications(platform),
                OutputPort.discard(), Bounds.standard().grant(HostService.NOTIFICATIONS));
    }

    private static String answer(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Nested
    @DisplayName("showing one")
    class Showing {

        @Test
        @DisplayName("write notification:// shows a title and a body")
        void writeShowsTitleAndBody() {
            ARecordingPlatform platform = new ARecordingPlatform();
            answer(grantedOn(platform), """
                    write notification:// [title: "Backup" body: "Finished at 14:02"]""");
            assertThat(platform.shown).singleElement().satisfies(shown -> {
                assertThat(shown.title()).isEqualTo("Backup");
                assertThat(shown.body()).contains("Finished at 14:02");
            });
        }

        @Test
        @DisplayName("a title alone shows no body")
        void titleAlone() {
            ARecordingPlatform platform = new ARecordingPlatform();
            answer(grantedOn(platform), """
                    write notification:// [title: "Backup"]""");
            assertThat(Lists.first(platform.shown).body()).isEmpty();
        }

        @Test
        @DisplayName("a spec with no title, an empty title or a field it does not know is an invalid argument")
        void invalidSpecs() {
            for (String spec : List.of("[body: {only a body}]", "[title: {}]", "[title: {t} sound: {ding}]",
                    "[title: 3]")) {
                ARecordingPlatform platform = new ARecordingPlatform();
                assertThat(errorId(grantedOn(platform), "write notification:// " + spec))
                        .as(spec).isEqualTo("invalid-arg");
                assertThat(platform.shown).as(spec).isEmpty();
            }
        }

        @Test
        @DisplayName("two writes with one tag show under one key, so the second replaces the first")
        void sameTagReplaces() {
            ARecordingPlatform platform = new ARecordingPlatform();
            answer(grantedOn(platform), """
                    write notification:// [title: "1 new message" tag: "inbox"]
                    write notification:// [title: "2 new messages" tag: "inbox"]""");
            assertThat(platform.keyShownAt(0)).isEqualTo(platform.keyShownAt(1));
        }

        @Test
        @DisplayName("two untagged writes show under two keys, so neither replaces the other")
        void untaggedNeverReplaces() {
            ARecordingPlatform platform = new ARecordingPlatform();
            answer(grantedOn(platform), """
                    write notification:// [title: "one"]
                    write notification:// [title: "two"]""");
            assertThat(platform.keyShownAt(0)).isNotEqualTo(platform.keyShownAt(1));
        }

        @Test
        @DisplayName("close takes back what the port showed, and not what a bare write showed")
        void closeTakesBackItsOwn() {
            ARecordingPlatform platform = new ARecordingPlatform();
            answer(grantedOn(platform), """
                    write notification:// [title: "bare" tag: "bare"]
                    n: open notification://
                    write n [title: "mine" tag: "mine"]
                    write n [title: "also mine"]
                    close n""");
            assertThat(platform.takenBack).containsExactlyInAnyOrder(platform.keyShownAt(1), platform.keyShownAt(2));
        }

        @Test
        @DisplayName("a notification the user clicked is not taken back when its port closes")
        void clickedIsNotTakenBack() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, """
                    n: open notification://
                    write n [title: "mine" tag: "mine"]""");
            platform.click(platform.keyShownAt(0));
            answer(interpreter, "wait [n 0.1] close n");
            assertThat(platform.takenBack).isEmpty();
        }
    }

    @Nested
    @DisplayName("hearing the user")
    class Hearing {

        private static final String LISTEN = """
                heard: copy []
                n: open notification://
                n/awake: func [event] [append heard reduce [to word! event/type event/data] false]
                """;

        @Test
        @DisplayName("a click is an active event with the tag in event/data")
        void clickIsActive() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN + """
                    write n [title: "New message" body: "From Sam" tag: "inbox"]""");
            platform.click(platform.keyShownAt(0));
            assertThat(answer(interpreter, "wait [n 0.1] heard")).isEqualTo("""
                    [active "inbox"]""");
        }

        @Test
        @DisplayName("a click is heard while the script waits on the port beside another one, as an app waits beside its window")
        void clickIsHeardBesideAnotherPort() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN + """
                    write n [title: "New message" tag: "inbox"]
                    quiet: open notification://""");
            platform.click(platform.keyShownAt(0));
            assertThat(answer(interpreter, "wait [quiet n 0.1] heard")).isEqualTo("""
                    [active "inbox"]""");
        }

        @Test
        @DisplayName("a click is heard while the script waits on the port and the system's event port")
        void clickIsHeardBesideTheEventPort() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN + """
                    write n [title: "New message" tag: "inbox"]""");
            platform.click(platform.keyShownAt(0));
            assertThat(answer(interpreter, "wait [system/ports/event n 0.1] heard")).isEqualTo("""
                    [active "inbox"]""");
        }

        @Test
        @DisplayName("a dismissal is a close event with the tag in event/data")
        void dismissalIsClose() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN + """
                    write n [title: "New message" tag: "inbox"]""");
            platform.dismiss(platform.keyShownAt(0));
            assertThat(answer(interpreter, "wait [n 0.1] heard")).isEqualTo("""
                    [close "inbox"]""");
        }

        @Test
        @DisplayName("an untagged notification is heard with none")
        void untaggedIsNone() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN + """
                    write n [title: "New message"]""");
            platform.click(platform.keyShownAt(0));
            assertThat(answer(interpreter, "wait [n 0.1] reduce [heard/1 type? heard/2]"))
                    .isEqualTo("[active #(none!)]");
        }

        @Test
        @DisplayName("a click on what a bare write showed goes to the port opened first")
        void bareWriteGoesToFirstPort() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, """
                    write notification:// [title: "bare" tag: "bare"]
                    """ + LISTEN + """
                    other: open notification://
                    other/awake: func [event] [append heard reduce ['other event/data] false]""");
            platform.click(platform.keyShownAt(0));
            assertThat(answer(interpreter, "wait [n 0.1] heard")).isEqualTo("""
                    [active "bare"]""");
        }

        @Test
        @DisplayName("a click with no port open waits for the first one the script opens")
        void clickWaitsForAPort() {
            ARecordingPlatform platform = new ARecordingPlatform();
            platform.click(Notification.keyForTag("clicked-before-start"));
            Interpreter interpreter = grantedOn(platform);
            assertThat(answer(interpreter, LISTEN + "wait [n 0.1] heard")).isEqualTo("""
                    [active "clicked-before-start"]""");
        }
    }

    @Nested
    @DisplayName("refusing")
    class Refusing {

        @Test
        @DisplayName("without the grant, nothing is shown and the answer is no-service")
        void withoutTheGrant() {
            ARecordingPlatform platform = new ARecordingPlatform();
            Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withNotifications(platform),
                    OutputPort.discard(), Bounds.standard());
            assertThat(errorId(interpreter, """
                    write notification:// [title: "Backup"]""")).isEqualTo("no-service");
            assertThat(errorId(interpreter, "open notification://")).isEqualTo("no-service");
            assertThat(platform.shown).isEmpty();
        }

        @Test
        @DisplayName("a platform that needs a packaged app answers no-service, saying so")
        void platformNeedsAnApp() {
            ARecordingPlatform platform = new ARecordingPlatform();
            platform.refusal = Optional.of(new NotificationPort.Unreachable("a packaged app is needed"));
            Interpreter interpreter = grantedOn(platform);
            assertThat(errorId(interpreter, """
                    write notification:// [title: "Backup"]""")).isEqualTo("no-service");
            assertThat(answer(interpreter, """
                    write notification:// [title: "Backup"]""")).contains("a packaged app is needed");
        }

        @Test
        @DisplayName("the user's refusal is cannot-open, saying the user refused")
        void userRefused() {
            ARecordingPlatform platform = new ARecordingPlatform();
            platform.refusal = Optional.of(new NotificationPort.RefusedByUser());
            assertThat(answer(grantedOn(platform), """
                    e: try [write notification:// [title: "Backup"]]
                    reduce [e/id e/arg1 e/arg2]""")).isEqualTo("""
                    [cannot-open notification:// "the user refused"]""");
        }

        @Test
        @DisplayName("an interpreter given no notifications answers no-service")
        void noPlatform() {
            Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts(),
                    OutputPort.discard(), Bounds.standard().grant(HostService.NOTIFICATIONS));
            assertThat(errorId(interpreter, """
                    write notification:// [title: "Backup"]""")).isEqualTo("no-service");
        }
    }

    private static String errorId(Interpreter interpreter, String source) {
        return answer(interpreter, "e: try [" + source + "] e/id");
    }
}
