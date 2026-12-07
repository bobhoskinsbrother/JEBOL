package org.jebol.adapter.cli;

import org.jebol.adapter.host.GeoClueLocation;
import org.jebol.adapter.host.MacLocation;
import org.jebol.adapter.host.WindowsLocation;
import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;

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
