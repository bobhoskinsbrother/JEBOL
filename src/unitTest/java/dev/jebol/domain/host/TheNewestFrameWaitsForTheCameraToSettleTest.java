package dev.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TheNewestFrameWaitsForTheCameraToSettleTest {

    private static final Duration HALF_A_SECOND = Duration.ofMillis(500);

    private final AtomicLong nanoseconds = new AtomicLong();
    private final NewestFrame newest = new NewestFrame(HALF_A_SECOND, nanoseconds::get);

    private static CameraFrame grey(int level) {
        byte[] pixel = {(byte) level, (byte) level, (byte) level, (byte) 255};
        return new CameraFrame(new FrameSize(1, 1), pixel);
    }

    private void offerAt(long milliseconds, CameraFrame frame) {
        nanoseconds.set(Duration.ofMillis(milliseconds).toNanos());
        newest.offer(frame);
    }

    @Test
    @DisplayName("a still is the first frame half a second or more after the first one")
    void firstSettledFrame() {
        offerAt(0, grey(10));
        offerAt(300, grey(20));
        offerAt(520, grey(30));
        offerAt(560, grey(40));
        assertThat(newest.awaitSettled(Duration.ofSeconds(30))).isEqualTo(grey(30));
    }

    @Test
    @DisplayName("a timeout that ends before the camera settles gives the newest frame it has")
    void timeoutBeforeSettling() {
        offerAt(0, grey(10));
        offerAt(100, grey(20));
        assertThat(newest.awaitSettled(Duration.ZERO)).isEqualTo(grey(20));
    }

    @Test
    @DisplayName("no frame at all by the timeout is a timeout")
    void noFrame() {
        assertThatThrownBy(() -> newest.awaitSettled(Duration.ZERO)).isInstanceOf(NewestFrame.TimedOut.class);
        assertThatThrownBy(() -> newest.awaitAny(Duration.ZERO)).isInstanceOf(NewestFrame.TimedOut.class);
    }

    @Test
    @DisplayName("waiting for any frame takes the newest at once, settled or not")
    void anyFrame() {
        offerAt(0, grey(10));
        offerAt(10, grey(20));
        assertThat(newest.awaitAny(Duration.ofSeconds(30))).isEqualTo(grey(20));
        assertThat(newest.newest()).contains(grey(20));
    }

    @Test
    @DisplayName("a camera that needs no settling gives its very first frame")
    void noSettling() {
        NewestFrame atOnce = new NewestFrame(Duration.ZERO, nanoseconds::get);
        atOnce.offer(grey(10));
        atOnce.offer(grey(20));
        assertThat(atOnce.awaitSettled(Duration.ofSeconds(30))).isEqualTo(grey(10));
    }

    private final class APauseFramesArriveIn implements PausePort {

        private final List<Long> asked = new ArrayList<>();
        private final Deque<CameraFrame> arriving = new ArrayDeque<>();
        private final long stepMilliseconds;
        private NewestFrame offeredTo;
        private int woken;

        private APauseFramesArriveIn(long stepMilliseconds, CameraFrame... frames) {
            this.stepMilliseconds = stepMilliseconds;
            arriving.addAll(List.of(frames));
        }

        @Override
        public boolean pauseFor(long milliseconds) {
            asked.add(milliseconds);
            nanoseconds.addAndGet(Duration.ofMillis(Math.min(milliseconds, stepMilliseconds)).toNanos());
            if (!arriving.isEmpty()) {
                offeredTo.offer(arriving.poll());
            }
            return true;
        }

        @Override
        public void wake() {
            woken++;
        }

        private NewestFrame newestFrame(Duration settling) {
            offeredTo = NewestFrame.throughPause(settling, nanoseconds::get, this);
            return offeredTo;
        }
    }

    @Test
    @DisplayName("waiting through a pause, a frame that arrives while it pauses ends the wait")
    void frameArrivesInPause() {
        APauseFramesArriveIn pause = new APauseFramesArriveIn(40, grey(10));
        assertThat(pause.newestFrame(Duration.ZERO).awaitAny(Duration.ofSeconds(30))).isEqualTo(grey(10));
        assertThat(pause.asked).containsExactly(30_000L);
    }

    @Test
    @DisplayName("waiting through a pause, no frame by the deadline is a timeout, pausing only for the time left")
    void noFrameInPause() {
        APauseFramesArriveIn pause = new APauseFramesArriveIn(100);
        NewestFrame waiting = pause.newestFrame(Duration.ZERO);
        assertThatThrownBy(() -> waiting.awaitAny(Duration.ofMillis(250))).isInstanceOf(NewestFrame.TimedOut.class);
        assertThat(pause.asked).containsExactly(250L, 150L, 50L);
    }

    @Test
    @DisplayName("waiting through a pause, a still settles on the first frame half a second after the first one")
    void settlesInPause() {
        APauseFramesArriveIn pause = new APauseFramesArriveIn(300, grey(10), grey(20), grey(30), grey(40));
        assertThat(pause.newestFrame(HALF_A_SECOND).awaitSettled(Duration.ofSeconds(30))).isEqualTo(grey(30));
    }

    @Test
    @DisplayName("a frame offered to a frame waiting through a pause wakes the pause")
    void offerWakesPause() {
        APauseFramesArriveIn pause = new APauseFramesArriveIn(100);
        pause.newestFrame(Duration.ZERO).offer(grey(10));
        assertThat(pause.woken).isEqualTo(1);
    }

    @Test
    @DisplayName("a frame offered from another thread wakes a waiting still")
    void wakesWaiter() throws InterruptedException {
        NewestFrame live = new NewestFrame(Duration.ZERO, System::nanoTime);
        AtomicReference<CameraFrame> taken = new AtomicReference<>();
        Thread waiting = Thread.ofVirtual().start(() -> taken.set(live.awaitSettled(Duration.ofSeconds(30))));
        live.awaitSomeoneWaiting();
        live.offer(grey(99));
        waiting.join(Duration.ofSeconds(30));
        assertThat(taken.get()).isEqualTo(grey(99));
    }
}
