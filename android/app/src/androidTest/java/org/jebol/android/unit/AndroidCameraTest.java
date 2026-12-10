package org.jebol.android.unit;

import android.Manifest;
import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import androidx.test.platform.app.InstrumentationRegistry;
import org.jebol.adapter.android.AndroidCamera;
import org.jebol.android.SystemsCameras;
import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.domain.host.CameraStream;
import org.jebol.domain.host.FrameSize;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AndroidCameraTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final AndroidCamera camera = new AndroidCamera(context, Optional.empty());

    private static final class Heard implements CameraFrames {

        private final LinkedBlockingQueue<CameraFrame> frames = new LinkedBlockingQueue<>();

        @Override
        public void arrived(CameraFrame frame) {
            frames.add(frame);
        }

        @Override
        public void lost(String because) {
        }

        CameraFrame next() throws InterruptedException {
            CameraFrame frame = frames.poll(10, TimeUnit.SECONDS);
            assertThat(frame).as("a frame within ten seconds").isNotNull();
            return frame;
        }
    }

    @BeforeEach
    void allowTheCamera() {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(), Manifest.permission.CAMERA);
    }

    private static boolean isNotOneColour(CameraFrame frame) {
        byte[] pixels = frame.redGreenBlueAlpha();
        for (int at = 4; at < pixels.length; at += 4) {
            if (pixels[at] != pixels[0] || pixels[at + 1] != pixels[1] || pixels[at + 2] != pixels[2]) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("the device's cameras are listed in the system's order, numbered from one, a back and a front among them")
    void listsBackAndFront() throws CameraAccessException {
        List<CameraFacing> systemsFacings = SystemsCameras.facingsInOrder(context);
        List<CameraDevice> cameras = camera.cameras();

        assertThat(cameras).extracting(CameraDevice::id)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, systemsFacings.size()).boxed().toList());
        assertThat(cameras).extracting(CameraDevice::facing).containsExactlyElementsOf(systemsFacings);
        assertThat(systemsFacings).contains(CameraFacing.BACK, CameraFacing.FRONT);
    }

    @Test
    @DisplayName("a still is a picture at the mode nearest 640x480, opaque and not one colour")
    void takesAStill() throws CameraAccessException {
        FrameSize asked = new FrameSize(640, 480);
        CameraFrame still = camera.still(CameraRequest.FIRST_CAMERA.withSize(asked), Duration.ofSeconds(20));

        assertThat(still.size()).isEqualTo(SystemsCameras.sizeNearest(context, Optional.empty(), asked));
        assertThat(still.redGreenBlueAlpha()[3]).isEqualTo((byte) 255);
        assertThat(isNotOneColour(still)).isTrue();
    }

    @Test
    @DisplayName("an open front camera streams frames of the size it says, and stops")
    void streamsTheFront() throws InterruptedException {
        Heard heard = new Heard();
        CameraStream stream = camera.open(CameraRequest.fromWords(List.of("front")).orElseThrow()
                .withSize(new FrameSize(320, 240)), heard);
        try {
            assertThat(stream.camera().facing()).isEqualTo(CameraFacing.FRONT);
            for (int each = 0; each < 3; each++) {
                assertThat(heard.next().size()).isEqualTo(stream.mode().size());
            }
        } finally {
            stream.stop();
        }
    }

    @Test
    @DisplayName("a camera number past the last is no such camera")
    void pastTheLast() {
        assertThatThrownBy(() -> camera.open(CameraRequest.fromWords(List.of("9")).orElseThrow(), new Heard()))
                .isInstanceOf(CameraPort.NoSuchCamera.class);
    }

    @Test
    @DisplayName("a camera already open is in use to a second opening")
    void secondOpeningIsInUse() {
        CameraStream first = camera.open(CameraRequest.FIRST_CAMERA, new Heard());
        try {
            assertThatThrownBy(() -> camera.open(CameraRequest.FIRST_CAMERA, new Heard()))
                    .isInstanceOf(CameraPort.InUse.class);
        } finally {
            first.stop();
        }
    }
}
