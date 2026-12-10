package org.jebol.adapter.host;

import org.jebol.domain.host.CameraPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TheWindowsCameraRefusesAsTheSystemDoesTest {

    private static final int ACCESS_DENIED = 0x80070005;
    private static final int SHARING_VIOLATION = 0x80070020;
    private static final int HARDWARE_FAILED_TO_STREAM = 0xC00D3704;
    private static final int DEVICE_INVALIDATED = 0xC00D3EA2;
    private static final int UNEXPECTED = 0x8000FFFF;
    private static final String OPENING = "opening the camera";

    @Test
    @DisplayName("access denied is the user's refusal when the camera switch is on, and no camera when it is off")
    void accessDenied() {
        assertThat(MediaFoundationCamera.translateFailure(ACCESS_DENIED, true, OPENING))
                .isInstanceOf(CameraPort.RefusedByUser.class);
        assertThat(MediaFoundationCamera.translateFailure(ACCESS_DENIED, false, OPENING))
                .isInstanceOf(CameraPort.Unreachable.class)
                .hasMessage(CameraPort.NO_CAMERA);
    }

    @Test
    @DisplayName("a camera another program holds is in use")
    void inUse() {
        assertThat(MediaFoundationCamera.translateFailure(SHARING_VIOLATION, true, OPENING))
                .isInstanceOf(CameraPort.InUse.class);
        assertThat(MediaFoundationCamera.translateFailure(HARDWARE_FAILED_TO_STREAM, true, OPENING))
                .isInstanceOf(CameraPort.InUse.class);
    }

    @Test
    @DisplayName("a camera unplugged between listing and opening is no such camera")
    void gone() {
        assertThat(MediaFoundationCamera.translateFailure(DEVICE_INVALIDATED, true, OPENING))
                .isInstanceOf(CameraPort.NoSuchCamera.class);
    }

    @Test
    @DisplayName("anything else is no-service naming the HRESULT and the step it came from")
    void other() {
        assertThat(MediaFoundationCamera.translateFailure(UNEXPECTED, true, "choosing the picture"))
                .isInstanceOf(CameraPort.Unreachable.class)
                .hasMessage("the camera failed with 0x8000ffff while choosing the picture");
    }

    @Test
    @DisplayName("a frame size and a frame rate are each two halves of one 64-bit attribute")
    void packedPairs() {
        long size = MediaFoundationCamera.pack(1280, 720);
        assertThat(size).isEqualTo(0x0000_0500_0000_02D0L);
        assertThat(MediaFoundationCamera.readHigh(size)).isEqualTo(1280);
        assertThat(MediaFoundationCamera.readLow(size)).isEqualTo(720);
        assertThat(MediaFoundationCamera.readRate(MediaFoundationCamera.pack(30000, 1001))).isCloseTo(29.97,
                within(0.01));
    }
}
