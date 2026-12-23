package org.jebol.adapter.cli;

import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.NotificationPort;

import java.util.Optional;

record LaunchedServices(BackgroundPort background, NotificationPort notifications, LocationPort location,
                        CameraPort camera) {

    static LaunchedServices forLaunch(Optional<PackagedApp> packaged, BackgroundPort background) {
        Optional<String> launcher = Optional.ofNullable(System.getProperty(PackagedApp.LAUNCHER_PROPERTY));
        String system = System.getProperty("os.name", "");
        return new LaunchedServices(background,
                LaunchedNotifications.forLaunch(packaged, launcher, system, System.getenv()),
                LaunchedLocation.forLaunch(packaged, launcher, system, System.getenv()),
                LaunchedCamera.forLaunch(packaged, launcher, system));
    }

    HostPorts attachTo(HostPorts ports) {
        return ports.withBackground(background)
                .withNotifications(notifications)
                .withLocation(location)
                .withCamera(camera);
    }
}
