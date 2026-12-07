package org.jebol.adapter.host;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.ColourBars;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "the camera on Linux is V4L2's, read here from a v4l2loopback device")
class TheLinuxCameraTest {

    private static final ColourBars BARS = new ColourBars(640, 480);

    private ALoopbackCamera loopback;
    private Interpreter interpreter;
    private int loopbackNumber;

    @BeforeEach
    void showBars() throws InterruptedException {
        loopback = ALoopbackCamera.startShowing(BARS);
        V4l2Camera linux = new V4l2Camera();
        loopbackNumber = linux.cameras().stream()
                .filter(camera -> camera.name().equals(ALoopbackCamera.LABEL))
                .mapToInt(CameraDevice::id)
                .findFirst()
                .orElseThrow(() -> new AssertionError("the loopback camera is not listed: " + linux.cameras()));
        interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withCamera(linux), OutputPort.discard(),
                Bounds.standard().grant(HostService.CAMERA));
    }

    @AfterEach
    void stopShowing() {
        loopback.close();
    }

    private String answer(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the loopback is listed by its card name, as external, with a number query gives")
    void listed() {
        assertThat(new V4l2Camera().cameras())
                .contains(new CameraDevice(loopbackNumber, ALoopbackCamera.LABEL, CameraFacing.EXTERNAL));
        assertThat(answer("""
                cams: query camera:// 'devices
                it: pick cams %d
                reduce [it/id it/name it/facing]""".formatted(loopbackNumber)))
                .isEqualTo("""
                        [%d "%s" external]""".formatted(loopbackNumber, ALoopbackCamera.LABEL));
    }

    @Test
    @DisplayName("read takes one still of the picture written into the camera, its size and its bars")
    void readStill() {
        assertThat(answer("shot: read camera://%d shot/size".formatted(loopbackNumber))).isEqualTo("640x480");
        ColourBars.assertBars(answer(BARS.sampleBarCentresInRebol("shot")));
    }

    @Test
    @DisplayName("an open port hears frames as read events, and copy takes the newest with its bars")
    void openStream() {
        assertThat(answer("""
                frames: 0
                cam: open camera://%d
                cam/awake: func [event] [if event/type = 'read [frames: frames + 1] frames >= 3]
                wait [cam 10]
                frames >= 3""".formatted(loopbackNumber))).isEqualTo("#(true)");
        answer("shot: copy cam");
        ColourBars.assertBars(answer(BARS.sampleBarCentresInRebol("shot")));
        assertThat(answer("close cam open? cam")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("an open port says the size and rate it gives: the only mode the loopback has")
    void givenMode() {
        assertThat(answer("""
                cam: open [scheme: 'camera host: "%d" size: 320x240 rate: 15]
                given: query cam [:size]
                close cam
                given""".formatted(loopbackNumber))).contains("640x480");
    }

    @Test
    @DisplayName("a camera number past the last is cannot-open, there being no such camera")
    void pastTheLast() {
        assertThat(answer("""
                e: try [read camera://99]
                reduce [e/id e/arg2]""")).isEqualTo("""
                [cannot-open "there is no such camera"]""");
    }
}
