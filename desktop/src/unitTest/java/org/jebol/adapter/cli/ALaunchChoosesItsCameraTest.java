package org.jebol.adapter.cli;

import org.jebol.adapter.host.V4l2Camera;
import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ALaunchChoosesItsCameraTest {

    private static final CameraFrames IGNORED = new CameraFrames() {

        @Override
        public void arrived(CameraFrame frame) {
        }

        @Override
        public void lost(String because) {
        }
    };

    @Test
    @DisplayName("on Linux a bare script reads V4L2's cameras")
    void linuxIsV4l2() {
        assertThat(LaunchedCamera.forLaunch(Optional.empty(), Optional.empty(), "Linux"))
                .isInstanceOf(V4l2Camera.class);
    }

    @Test
    @DisplayName("on a Mac a bare script lists no camera and opening one says a packaged app is needed")
    void macNeedsAnApp() {
        CameraPort camera = LaunchedCamera.forLaunch(Optional.empty(), Optional.empty(), "Mac OS X");
        assertThat(camera.cameras()).isEmpty();
        assertThatThrownBy(() -> camera.open(CameraRequest.FIRST_CAMERA, IGNORED))
                .isInstanceOf(CameraPort.Unreachable.class)
                .hasMessageContaining("a packaged app is needed");
    }

    @Test
    @DisplayName("a system with no camera adapter lists none and opening one is no-service")
    void otherHasNone() {
        CameraPort camera = LaunchedCamera.forLaunch(Optional.empty(), Optional.empty(), "FreeBSD");
        assertThat(camera.cameras()).isEmpty();
        assertThatThrownBy(() -> camera.open(CameraRequest.FIRST_CAMERA, IGNORED))
                .isInstanceOf(CameraPort.Unreachable.class);
    }
}
