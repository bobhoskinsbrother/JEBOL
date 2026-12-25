package org.jebol.dev;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(30)
class AnOpenPageIsToldOfAChangeTest {

    private static final String TO_START_AGAIN = "event: start-again\ndata: changed\n\n";

    private final OpenPages pages = new OpenPages();

    private static final class StandInPage extends OutputStream {

        private final ByteArrayOutputStream arriving = new ByteArrayOutputStream();
        private final BlockingQueue<String> heard = new LinkedBlockingQueue<>();

        @Override
        public void write(int octet) {
            arriving.write(octet);
        }

        @Override
        public void flush() {
            heard.add(arriving.toString(StandardCharsets.UTF_8));
            arriving.reset();
        }
    }

    private CompletableFuture<Void> listen(StandInPage page, String start) {
        return CompletableFuture.runAsync(() -> {
            try {
                pages.tell(start, page);
            } catch (IOException gone) {
                throw new UncheckedIOException(gone);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        }, work -> Thread.ofVirtual().start(work));
    }

    @Test
    @DisplayName("every open page hears that it is to start again, once, and its connection ends")
    void tellsEveryPage() throws Exception {
        StandInPage one = new StandInPage();
        StandInPage other = new StandInPage();
        CompletableFuture<Void> first = listen(one, pages.currentStart());
        CompletableFuture<Void> second = listen(other, pages.currentStart());

        pages.startAgain();

        first.join();
        second.join();
        assertThat(one.heard).containsExactly(TO_START_AGAIN);
        assertThat(other.heard).containsExactly(TO_START_AGAIN);
    }

    @Test
    @DisplayName("a page that was given its files before the change hears of it when it listens afterwards")
    void tellsAPageThatWasStillFetching() {
        String before = pages.currentStart();
        pages.startAgain();
        StandInPage late = new StandInPage();

        listen(late, before).join();

        assertThat(late.heard).containsExactly(TO_START_AGAIN);
    }

    @Test
    @DisplayName("a page of a server that was stopped starts again when another takes its place")
    void tellsAPageOfAnotherServer() {
        StandInPage left = new StandInPage();

        listen(left, new OpenPages().currentStart()).join();

        assertThat(left.heard).containsExactly(TO_START_AGAIN);
    }

    @Test
    @DisplayName("a problem is shown on the page line for line, and the page goes on listening")
    void showsAProblem() throws Exception {
        StandInPage page = new StandInPage();
        CompletableFuture<Void> listening = listen(page, pages.currentStart());

        pages.showProblem("part.reb does not load:\n** Syntax error");
        assertThat(page.heard.take())
                .isEqualTo("event: problem\ndata: part.reb does not load:\ndata: ** Syntax error\n\n");
        pages.showProblem("other.reb does not load");
        assertThat(page.heard.take()).isEqualTo("event: problem\ndata: other.reb does not load\n\n");
        pages.startAgain();

        listening.join();
        assertThat(page.heard).containsExactly(TO_START_AGAIN);
    }

    @Test
    @DisplayName("a page opened while a script is broken is shown why, and one opened once it is mended is not")
    void showsWhatIsStillBroken() throws Exception {
        pages.showProblem("part.reb does not load");
        StandInPage during = new StandInPage();
        listen(during, pages.currentStart());
        assertThat(during.heard.take()).contains("part.reb does not load");

        pages.startAgain();
        StandInPage after = new StandInPage();
        CompletableFuture<Void> listening = listen(after, pages.currentStart());
        pages.startAgain();

        listening.join();
        assertThat(after.heard).containsExactly(TO_START_AGAIN);
    }
}
