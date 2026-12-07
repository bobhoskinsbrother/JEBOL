package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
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
