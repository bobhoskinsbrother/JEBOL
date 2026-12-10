package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ACameraTakesAStillThroughItsStreamTest {

    private static final CameraDevice WEBCAM = new CameraDevice(1, "Webcam", CameraFacing.EXTERNAL);
    private static final CameraMode VGA = new CameraMode(new FrameSize(1, 1), 30);

    private static CameraFrame grey(int level) {
        return new CameraFrame(new FrameSize(1, 1), new byte[]{(byte) level, (byte) level, (byte) level, (byte) 255});
    }

    private static final class AStreamingCamera implements CameraPort {

        private final List<CameraFrame> sends;
        private final List<String> happened = new ArrayList<>();

        AStreamingCamera(List<CameraFrame> sends) {
            this.sends = sends;
        }

        @Override
        public List<CameraDevice> cameras() {
            return List.of(WEBCAM);
        }

        @Override
        public CameraStream open(CameraRequest asked, CameraFrames frames) {
            happened.add("opened");
            sends.forEach(frames::arrived);
            return new CameraStream() {

                @Override
                public CameraDevice camera() {
                    return WEBCAM;
                }

                @Override
                public CameraMode mode() {
                    return VGA;
                }

                @Override
                public void stop() {
                    happened.add("stopped");
                }
            };
        }

        @Override
        public Duration settling() {
            return Duration.ZERO;
        }
    }

    @Test
    @DisplayName("a still opens the camera, takes its settled frame and stops it")
    void stillThroughStream() {
        AStreamingCamera camera = new AStreamingCamera(List.of(grey(10), grey(20)));

        assertThat(camera.still(CameraRequest.FIRST_CAMERA, Duration.ofSeconds(5))).isEqualTo(grey(10));
        assertThat(camera.happened).containsExactly("opened", "stopped");
    }

    @Test
    @DisplayName("a camera that sends nothing by the timeout times out, and is still stopped")
    void stillTimesOut() {
        AStreamingCamera camera = new AStreamingCamera(List.of());

        assertThatThrownBy(() -> camera.still(CameraRequest.FIRST_CAMERA, Duration.ZERO))
                .isInstanceOf(NewestFrame.TimedOut.class);
        assertThat(camera.happened).containsExactly("opened", "stopped");
    }
}
