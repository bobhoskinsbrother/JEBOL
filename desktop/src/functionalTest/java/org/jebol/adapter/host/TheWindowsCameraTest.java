package org.jebol.adapter.host;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "the camera on Windows is Media Foundation's, read from an ONVIF camera served on the machine and paired to it")
class TheWindowsCameraTest {

    private static AnOnvifCamera onvif;

    @BeforeAll
    static void pairTheCamera() {
        WindowsPrivacySwitches.CAMERA.switchAppsOn();
        onvif = AnOnvifCamera.onThisMachine();
        NetworkCameraPairing.unpair(AnOnvifCamera.DEVICE);
        NetworkCameraPairing.Outcome paired = NetworkCameraPairing.pair(AnOnvifCamera.DEVICE);
        assertThat(paired.isPaired()).as("pairing status %d, asked %s, the camera heard %s", paired.status(),
                paired.asked(), onvif.heard()).isTrue();
    }

    @AfterAll
    static void unpairTheCamera() throws IOException {
        NetworkCameraPairing.unpair(AnOnvifCamera.DEVICE);
        onvif.close();
    }

    private final MediaFoundationCamera windows = new MediaFoundationCamera();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withCamera(windows), OutputPort.discard(),
            Bounds.standard().grant(HostService.CAMERA));

    private String answer(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the machine's cameras are listed, numbered from one, external, each with a name")
    void listed() {
        assertThat(windows.cameras()).isNotEmpty();
        assertThat(windows.cameras()).allSatisfy(camera -> {
            assertThat(camera.facing()).isEqualTo(CameraFacing.EXTERNAL);
            assertThat(camera.name()).isNotBlank();
        });
        assertThat(windows.cameras()).extracting(CameraDevice::id).startsWith(1);
    }

    @Test
    @DisplayName("read takes one opaque still at the size the camera gives nearest 640x480")
    void readStill() {
        assertThat(answer("""
                shot: read [scheme: 'camera size: 640x480]
                reduce [image? shot shot/size/x > 0 shot/size/y > 0 shot/1/4]"""))
                .isEqualTo("[#(true) #(true) #(true) 255]");
    }

    @Test
    @DisplayName("an open port hears frames as read events at the size query says, and copy takes the newest")
    void openStream() {
        assertThat(answer("""
                frames: 0
                cam: open camera://
                cam/awake: func [event] [if event/type = 'read [frames: frames + 1] frames >= 3]
                wait [cam 20]
                shot: copy cam
                given: query cam 'size
                close cam
                reduce [frames >= 3 shot/size = given open? cam]"""))
                .isEqualTo("[#(true) #(true) #(false)]");
    }

    @Test
    @DisplayName("a camera number past the last is cannot-open, there being no such camera")
    void pastTheLast() {
        assertThat(answer("""
                e: try [read camera://99]
                reduce [e/id e/arg2]""")).isEqualTo("""
                [cannot-open "there is no such camera"]""");
    }

    @Test
    @DisplayName("the desktop apps' camera switch off in Settings is cannot-open, the user having refused")
    void desktopAppsOffIsRefused() {
        WindowsPrivacySwitches.CAMERA.switchDesktopAppsOff();
        try {
            assertThat(answer("""
                    e: try [read camera://1]
                    reduce [e/id e/arg1 e/arg2]""")).isEqualTo("""
                    [cannot-open camera://1 "the user refused"]""");
        } finally {
            WindowsPrivacySwitches.CAMERA.switchAppsOn();
        }
    }

    @Test
    @DisplayName("the user's camera switch off in Settings is no-service, there being no camera")
    void userCameraOffIsNoService() {
        WindowsPrivacySwitches.CAMERA.switchUserOff();
        try {
            assertThat(answer("e: try [read camera://1] e/id")).isEqualTo("no-service");
            assertThat(answer("form try [read camera://1]")).contains(CameraPort.NO_CAMERA);
        } finally {
            WindowsPrivacySwitches.CAMERA.switchAppsOn();
        }
    }
}
