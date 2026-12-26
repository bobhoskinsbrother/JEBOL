package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.MacCamera;
import dev.jebol.adapter.host.MediaFoundationCamera;
import dev.jebol.adapter.host.V4l2Camera;
import dev.jebol.domain.host.CameraDevice;
import dev.jebol.domain.host.CameraFrames;
import dev.jebol.domain.host.CameraPort;
import dev.jebol.domain.host.CameraRequest;
import dev.jebol.domain.host.CameraStream;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class LaunchedCamera {

    private LaunchedCamera() {
    }

    static CameraPort forLaunch(Optional<PackagedApp> packaged, Optional<String> launcher, String systemName) {
        String system = systemName.toLowerCase(Locale.ROOT);
        if (system.startsWith("linux")) {
            return new V4l2Camera();
        }
        if (system.startsWith("windows")) {
            return new MediaFoundationCamera();
        }
        Optional<String> identity = packaged.filter(app -> launcher.isPresent()).map(PackagedApp::identity);
        if (system.startsWith("mac") && identity.isPresent()) {
            return MacCamera.startedFor(identity.get());
        }
        if (system.startsWith("mac")) {
            return new NeedingAPackagedApp();
        }
        return CameraPort.none();
    }

    private static final class NeedingAPackagedApp implements CameraPort {

        @Override
        public List<CameraDevice> cameras() {
            return List.of();
        }

        @Override
        public CameraStream open(CameraRequest asked, CameraFrames frames) {
            throw new Unreachable("a packaged app is needed: this system gives the camera only to an app it has "
                    + "installed");
        }
    }
}
