package dev.jebol.adapter.host;

import dev.jebol.domain.host.CameraFrame;
import dev.jebol.domain.host.CameraFrames;
import dev.jebol.domain.host.CameraPort;
import dev.jebol.domain.host.CameraRequest;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

@RunsOn(value = TestTarget.DESKTOP_MAC, because = "the camera on macOS is AVFoundation's")
class TheMacCameraTest {

    private static final CameraFrames IGNORED = new CameraFrames() {

        @Override
        public void arrived(CameraFrame frame) {
        }

        @Override
        public void lost(String because) {
        }
    };

    @Test
    @DisplayName("a process outside the app's bundle may list the cameras but opening one says a packaged app is needed")
    void needsTheBundle() {
        CameraPort camera = MacCamera.startedFor("dev.jebol.not-this-process");

        assertThatNoException().isThrownBy(camera::cameras);
        assertThatThrownBy(() -> camera.open(CameraRequest.FIRST_CAMERA, IGNORED))
                .isInstanceOf(CameraPort.Unreachable.class)
                .hasMessageContaining("a packaged app is needed");
    }
}
