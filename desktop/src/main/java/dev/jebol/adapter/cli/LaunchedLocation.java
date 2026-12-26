package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.GeoClueLocation;
import dev.jebol.adapter.host.MacLocation;
import dev.jebol.adapter.host.WindowsLocation;
import dev.jebol.domain.host.LocationMoves;
import dev.jebol.domain.host.LocationPort;
import dev.jebol.domain.host.LocationRequest;
import dev.jebol.domain.host.LocationWatch;
import dev.jebol.domain.host.Position;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class LaunchedLocation {

    private LaunchedLocation() {
    }

    static LocationPort forLaunch(Optional<PackagedApp> packaged, Optional<String> launcher, String systemName,
                                  Map<String, String> environment) {
        String system = systemName.toLowerCase(Locale.ROOT);
        Optional<String> identity = packaged.filter(app -> launcher.isPresent()).map(PackagedApp::identity);
        if (system.startsWith("linux")) {
            return GeoClueLocation.forLaunch(identity, environment);
        }
        if (system.startsWith("windows")) {
            return new WindowsLocation();
        }
        if (system.startsWith("mac") && identity.isPresent()) {
            return MacLocation.startedFor(identity.get());
        }
        return new NeedingAPackagedApp();
    }

    private static final class NeedingAPackagedApp implements LocationPort {

        @Override
        public Position read(LocationRequest asked, Duration timeout) {
            throw refuse();
        }

        @Override
        public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
            throw refuse();
        }

        private Unreachable refuse() {
            return new Unreachable("a packaged app is needed: this system gives location only to an app it has "
                    + "installed");
        }
    }
}
