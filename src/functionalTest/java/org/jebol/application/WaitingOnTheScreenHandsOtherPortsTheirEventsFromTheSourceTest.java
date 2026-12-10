package org.jebol.application;

import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraMode;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.domain.host.CameraStream;
import org.jebol.domain.host.FrameSize;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WaitingOnTheScreenHandsOtherPortsTheirEventsFromTheSourceTest {

    private static final CameraDevice WEBCAM = new CameraDevice(1, "Desk webcam", CameraFacing.EXTERNAL);
    private static final CameraFrame ONE_PIXEL =
            new CameraFrame(new FrameSize(1, 1), new byte[] {(byte) 255, 0, 0, (byte) 255});

    private static final class ACameraThatShowsOneFrame implements CameraPort {

        @Override
        public List<CameraDevice> cameras() {
            return List.of(WEBCAM);
        }

        @Override
        public Duration settling() {
            return Duration.ZERO;
        }

        @Override
        public CameraStream open(CameraRequest asked, CameraFrames frames) {
            frames.arrived(ONE_PIXEL);
            return new CameraStream() {

                @Override
                public CameraDevice camera() {
                    return WEBCAM;
                }

                @Override
                public CameraMode mode() {
                    return new CameraMode(new FrameSize(1, 1), 30);
                }

                @Override
                public void stop() {
                }
            };
        }
    }

    private static String answer(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(RecordingScreen.measure(1024, 768))
                        .withCamera(new ACameraThatShowsOneFrame()),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).grant(HostService.CAMERA)
                        .withTimeLimit(Duration.ofSeconds(10)));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a timed wait on the event port alone still hands the camera its frame, as R3's system port hands every queued event to its own port")
    void timed() {
        assertThat(answer("""
                window: view/no-wait make gob! [size: 100x100]
                heard: 0
                cam: open camera://
                cam/awake: func [event] [if event/type = 'read [heard: heard + 1] false]
                wait [system/ports/event 0.2]
                heard""")).isEqualTo("1");
    }

    @Test
    @Timeout(5)
    @DisplayName("and so does a wait on the event port with no time, which the camera's awake ends by closing the window")
    void untimed() {
        assertThat(answer("""
                window: view/no-wait make gob! [size: 100x100]
                heard: 0
                cam: open camera://
                cam/awake: func [event] [heard: heard + 1 unview window false]
                wait system/ports/event
                heard""")).isEqualTo("1");
    }
}
