package dev.jebol.adapter.cli;

import dev.jebol.domain.host.BackgroundPort;
import dev.jebol.domain.host.CameraPort;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.LocationPort;
import dev.jebol.domain.host.NotificationPort;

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
