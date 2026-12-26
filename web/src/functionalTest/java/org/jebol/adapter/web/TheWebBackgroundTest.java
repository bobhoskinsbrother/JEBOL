package org.jebol.adapter.web;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.Scheduled;
import org.jebol.domain.host.Timing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class TheWebBackgroundTest {

    private static final Firing SYNC = new Firing(Firing.Kind.JOB, "sync",
            new Timing.Every(15, Timing.Unit.MINUTES), "sync.reb");

    private static final class ARecordingPage implements PageRoundTrip {

        private final List<String> asked = new ArrayList<>();
        private final Function<String, String> answering;

        private ARecordingPage(Function<String, String> answering) {
            this.answering = answering;
        }

        @Override
        public PageAnswer ask(PageAsk ask) {
            String written = ask.writeNumbered(1);
            asked.add(written);
            return new PageAnswer(answering.apply(written));
        }
    }

    private static final String GIVEN = """
            {"type":"answer","ask":1,"answer":"given"}""";
    private static final String DECLINED = """
            {"type":"answer","ask":1,"answer":"declined"}""";
    private static final String REFUSED = """
            {"type":"answer","ask":1,"answer":"refused","why":"this browser has no Periodic Background Sync"}""";
    private static final String LISTED = """
            {"type":"answer","ask":1,"answer":"given","scheduled":[{"name":"sync","timing":"every 15 MINUTES","script":"sync.reb"}]}""";
    private static final String FOUND = """
            {"type":"answer","ask":1,"answer":"given","found":true}""";

    @Test
    @DisplayName("a scheduled-job asks the page to register a periodic sync, every interval at least")
    void schedulesAPeriodicSync() {
        ARecordingPage page = new ARecordingPage(written -> GIVEN);

        Scheduled scheduled = new WebBackground(page).schedule(SYNC);

        assertThat(scheduled).isEqualTo(new Scheduled(SYNC, true));
        assertThat(page.asked.getFirst())
                .contains("schedule")
                .contains("sync")
                .contains("every 15 MINUTES")
                .contains("sync.reb")
                .contains("900000");
    }

    @Test
    @DisplayName("a browser with no Periodic Background Sync refuses, and the script meets no-service")
    void aBrowserWithoutItRefuses() {
        ARecordingPage page = new ARecordingPage(written -> REFUSED);

        assertThatExceptionOfType(BackgroundPort.Unreachable.class)
                .isThrownBy(() -> new WebBackground(page).schedule(SYNC))
                .withMessage("this browser has no Periodic Background Sync");
    }

    @Test
    @DisplayName("what is scheduled is read back from the page's periodic syncs")
    void listsWhatIsScheduled() {
        ARecordingPage page = new ARecordingPage(written -> LISTED);

        assertThat(new WebBackground(page).listScheduled()).containsExactly(new Scheduled(SYNC, true));
    }

    @Test
    @DisplayName("cancel asks the page to unregister one by name, and answers whether there was one")
    void cancels() {
        ARecordingPage page = new ARecordingPage(written -> FOUND);

        assertThat(new WebBackground(page).cancel("sync")).isTrue();
        assertThat(page.asked.getFirst()).contains("cancel-scheduled").contains("sync");
    }

    @Test
    @DisplayName("an alarm and a foreground-service are refused, since a page has neither")
    void refusesWhatAPageCannotDo() {
        WebBackground background = new WebBackground(new ARecordingPage(written -> GIVEN));

        assertThatExceptionOfType(BackgroundPort.Unreachable.class)
                .isThrownBy(() -> background.keepRunning("Syncing"));
        assertThatExceptionOfType(BackgroundPort.Unreachable.class)
                .isThrownBy(() -> background.schedule(new Firing(Firing.Kind.ALARM, "wake",
                        new Timing.At(Optional.empty(), LocalTime.of(7, 0)), "morning.reb")));
    }

    @Test
    @DisplayName("a firing the page passes on is taken by the script, once")
    void aFiringIsTakenOnce() {
        WebBackground background = new WebBackground(new ARecordingPage(written -> GIVEN));

        background.hear(new Fired(Firing.Kind.JOB, "sync"));

        assertThat(background.takeFired()).contains(new Fired(Firing.Kind.JOB, "sync"));
        assertThat(background.takeFired()).isEmpty();
    }

    @Test
    @DisplayName("a firing is the script's only once the page says it is still there to take")
    void aFiringThePageNoLongerHasIsNotTaken() {
        ARecordingPage page = new ARecordingPage(written -> DECLINED);
        WebBackground background = new WebBackground(page);

        background.hear(new Fired(Firing.Kind.JOB, "sync"));

        assertThat(background.takeFired()).isEmpty();
        assertThat(page.asked.getFirst()).contains("take-job").contains("sync");
    }

    @Test
    @DisplayName("the page is told when the script of a firing it gave is done")
    void thePageIsToldWhenAFiringIsDone() {
        ARecordingPage page = new ARecordingPage(written -> GIVEN);

        new WebBackground(page).finish(new Fired(Firing.Kind.JOB, "sync"));

        assertThat(page.asked.getFirst()).contains("finish-job").contains("sync");
    }

    @Test
    @DisplayName("a firing that started the interpreter itself is taken with no page to ask")
    void aFiringThatStartedTheAppNeedsNoPage() {
        ARecordingPage page = new ARecordingPage(written -> DECLINED);
        WebBackground background = new WebBackground(page);

        background.hear(new Fired(Firing.Kind.JOB, "sync", true));

        assertThat(background.takeFired()).contains(new Fired(Firing.Kind.JOB, "sync", true));
        assertThat(page.asked).isEmpty();
    }

    @Test
    @DisplayName("a page grants scheduled-job, and marks foreground-service and alarm as not present")
    void thePagesBounds() {
        var bounds = new ShippedPageBounds().bounds();

        assertThat(bounds.grants(HostService.SCHEDULED_JOB)).isTrue();
        assertThat(bounds.isUnavailable(HostService.FOREGROUND_SERVICE)).isTrue();
        assertThat(bounds.isUnavailable(HostService.ALARM)).isTrue();
    }
}
