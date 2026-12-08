package org.jebol.adapter.host;

import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(300)
@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "Windows' own Geolocator, over WinRT, and its Settings switches")
class WindowsLocationTest {

    private static final LocationRequest FINE = new LocationRequest(LocationPrecision.FINE, false);
    private static final Duration READ_WITHIN = Duration.ofSeconds(30);

    private final WindowsLocation location = new WindowsLocation();

    private static final class Heard implements LocationMoves {

        private final LinkedBlockingQueue<String> moves = new LinkedBlockingQueue<>();

        @Override
        public void moved(Position position) {
            moves.add("moved" + elsewhereThanTheCallbackThread());
        }

        @Override
        public void lost(String because) {
            moves.add("lost " + because + elsewhereThanTheCallbackThread());
        }

        private static String elsewhereThanTheCallbackThread() {
            return SingleThreadCallback.windows().isCurrent() ? "" : " on " + Thread.currentThread().getName();
        }

        String next() throws InterruptedException {
            return moves.poll(60, TimeUnit.SECONDS);
        }
    }

    @BeforeEach
    void switchLocationOn() {
        TheWindowsLocationSwitches.switchAppsLocationOn();
    }

    @AfterAll
    static void switchLocationOff() {
        TheWindowsLocationSwitches.switchAppsLocationOff();
    }

    @Test
    @DisplayName("read answers Windows' position, through the operation whose interface is named by its signature")
    void reads() {
        Position here = location.read(FINE, READ_WITHIN);

        assertThat(here.latitude()).isBetween(-90.0, 90.0).isNotZero();
        assertThat(here.longitude()).isBetween(-180.0, 180.0).isNotZero();
        assertThat(here.accuracy()).isPositive();
        assertThat(here.time()).isBefore(ZonedDateTime.now().plusMinutes(1));
        assertThat(here.precision()).isEqualTo(LocationPrecision.FINE);
    }

    @Test
    @DisplayName("the desktop apps' switch off is the user's refusal")
    void desktopAppsOffIsRefused() {
        TheWindowsLocationSwitches.switchDesktopAppsOff();

        assertThatThrownBy(() -> location.read(FINE, READ_WITHIN)).isInstanceOf(LocationPort.RefusedByUser.class);
    }

    @Test
    @DisplayName("the user's location switch off is unreachable, saying location is off")
    void userLocationOffIsOff() {
        TheWindowsLocationSwitches.switchUserLocationOff();

        assertThatThrownBy(() -> location.read(FINE, READ_WITHIN))
                .isInstanceOf(LocationPort.Unreachable.class).hasMessage("location is off");
    }

    @Test
    @DisplayName("a watch hears a position, and location switched off while watching is heard as lost")
    void watches() throws InterruptedException {
        Heard heard = new Heard();
        LocationWatch watch = location.watch(FINE, heard);
        try {
            assertThat(heard.next()).isEqualTo("moved");

            TheWindowsLocationSwitches.switchUserLocationOff();

            String next = heard.next();
            while ("moved".equals(next)) {
                next = heard.next();
            }
            assertThat(next).isEqualTo("lost location is off");
        } finally {
            watch.stop();
        }
    }
}
