package org.jebol.adapter.host;

import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.jebol.testing.TestTarget.DESKTOP_LINUX;

@RunsOn(value = DESKTOP_LINUX, because = "V4L2 and its device files are Linux's")
class TheLinuxCameraRefusesAsTheSystemDoesTest {

    private static final CameraFrames IGNORED = new CameraFrames() {

        @Override
        public void arrived(CameraFrame frame) {
        }

        @Override
        public void lost(String because) {
        }
    };

    @Test
    @DisplayName("a device file the user may not open is the user's refusal")
    void permissionIsRefusal() {
        assertThat(V4l2Camera.translateErrno(LinuxLibc.EACCES)).isInstanceOf(CameraPort.RefusedByUser.class);
        assertThat(V4l2Camera.translateErrno(LinuxLibc.EPERM)).isInstanceOf(CameraPort.RefusedByUser.class);
    }

    @Test
    @DisplayName("a camera another program streams from is in use")
    void busyIsInUse() {
        assertThat(V4l2Camera.translateErrno(LinuxLibc.EBUSY)).isInstanceOf(CameraPort.InUse.class);
    }

    @Test
    @DisplayName("a device that went away between listing and opening is no such camera")
    void goneIsNoSuchCamera() {
        assertThat(V4l2Camera.translateErrno(LinuxLibc.ENOENT)).isInstanceOf(CameraPort.NoSuchCamera.class);
        assertThat(V4l2Camera.translateErrno(LinuxLibc.ENODEV)).isInstanceOf(CameraPort.NoSuchCamera.class);
    }

    @Test
    @DisplayName("any other failure is no-service, naming the errno")
    void otherIsUnreachable() {
        assertThat(V4l2Camera.translateErrno(LinuxLibc.EINVAL)).isInstanceOf(CameraPort.Unreachable.class)
                .hasMessageContaining("22");
    }

    @Test
    @DisplayName("a machine with no video device lists no camera, and opening one is no-service")
    void noDevices(@TempDir Path folder) throws IOException {
        Path devices = Files.createDirectory(folder.resolve("dev"));
        Files.createFile(devices.resolve("null"));
        V4l2Camera none = new V4l2Camera(devices, folder.resolve("sys"));
        assertThat(none.cameras()).isEmpty();
        assertThatThrownBy(() -> none.open(CameraRequest.FIRST_CAMERA, IGNORED))
                .isInstanceOf(CameraPort.Unreachable.class)
                .hasMessage(CameraPort.NO_CAMERA);
    }

    @Test
    @DisplayName("a video node that is not a device lists nothing, as one with no capture would not")
    void notADevice(@TempDir Path folder) throws IOException {
        Path devices = Files.createDirectory(folder.resolve("dev"));
        Files.createFile(devices.resolve("video0"));
        assertThat(new V4l2Camera(devices, folder.resolve("sys")).cameras()).isEmpty();
    }
}
