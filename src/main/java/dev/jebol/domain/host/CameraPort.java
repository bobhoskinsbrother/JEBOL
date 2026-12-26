package dev.jebol.domain.host;

import java.time.Duration;
import java.util.List;

public interface CameraPort {

    List<CameraDevice> cameras();

    CameraStream open(CameraRequest asked, CameraFrames frames);

    default Duration settling() {
        return SETTLING;
    }

    default NewestFrame newestFrame(PausePort pause) {
        return new NewestFrame(settling(), System::nanoTime);
    }

    default CameraFrame still(CameraRequest asked, Duration timeout) {
        return still(asked, timeout, PausePort.none());
    }

    default CameraFrame still(CameraRequest asked, Duration timeout, PausePort pause) {
        NewestFrame newest = newestFrame(pause);
        CameraStream stream = open(asked, new CameraFrames() {

            @Override
            public void arrived(CameraFrame frame) {
                newest.offer(frame);
            }

            @Override
            public void lost(String because) {
            }
        });
        try {
            return newest.awaitSettled(timeout);
        } finally {
            stream.stop();
        }
    }

    Duration SETTLING = Duration.ofMillis(500);

    final class Unreachable extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public Unreachable(String because) {
            super(because, null, false, false);
        }
    }

    final class RefusedByUser extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public RefusedByUser() {
            super("the user refused", null, false, false);
        }
    }

    final class NoSuchCamera extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public NoSuchCamera() {
            super("there is no such camera", null, false, false);
        }
    }

    final class InUse extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public InUse() {
            super("the camera is in use", null, false, false);
        }
    }

    String NO_CAMERA = "there is no camera";

    static CameraPort none() {
        return new CameraPort() {

            @Override
            public List<CameraDevice> cameras() {
                return List.of();
            }

            @Override
            public CameraStream open(CameraRequest asked, CameraFrames frames) {
                throw new Unreachable("this interpreter was given no camera");
            }
        };
    }
}
