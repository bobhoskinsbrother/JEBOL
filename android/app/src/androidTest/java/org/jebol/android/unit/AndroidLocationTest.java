package org.jebol.android.unit;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.jebol.adapter.android.AndroidLocation;
import org.jebol.android.fixtures.TestLocationProviders;
import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AndroidLocationTest {

    private static final LocationRequest FINE = new LocationRequest(LocationPrecision.FINE, false);
    private static final LocationRequest COARSE = new LocationRequest(LocationPrecision.COARSE, false);

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final TestLocationProviders providers = TestLocationProviders.takeOver();
    private final AndroidLocation location = new AndroidLocation(context, Optional.empty());

    private static final class Heard implements LocationMoves {

        private final LinkedBlockingQueue<String> moves = new LinkedBlockingQueue<>();

        @Override
        public void moved(Position position) {
            moves.add("moved " + position.latitude());
        }

        @Override
        public void lost(String because) {
            moves.add("lost " + because);
        }

        String next() throws InterruptedException {
            return moves.poll(10, TimeUnit.SECONDS);
        }
    }

    @AfterEach
    void giveTheDeviceItsProvidersBack() {
        providers.close();
    }

    @Test
    @DisplayName("read answers the provider's position, with its accuracy, its height above the ellipsoid and precision fine")
    void readsFine() {
        providers.placeAt(52.5163, 13.3777, 34.0);

        Position here = location.read(FINE, Duration.ofSeconds(10));

        assertThat(here.latitude()).isEqualTo(52.5163);
        assertThat(here.longitude()).isEqualTo(13.3777);
        assertThat(here.accuracy()).isEqualTo(12.5);
        assertThat(here.altitude()).hasValue(34.0);
        assertThat(here.precision()).isEqualTo(LocationPrecision.FINE);
    }

    @Test
    @DisplayName("a coarse read says coarse")
    void readsCoarse() {
        providers.placeAt(52.5163, 13.3777, 34.0);

        assertThat(location.read(COARSE, Duration.ofSeconds(10)).precision()).isEqualTo(LocationPrecision.COARSE);
    }

    @Test
    @DisplayName("location switched off is unreachable, saying location is off")
    void offIsUnreachable() {
        providers.switchLocation(false);

        assertThatThrownBy(() -> location.read(FINE, Duration.ofSeconds(1)))
                .isInstanceOf(LocationPort.Unreachable.class).hasMessage("location is off");
    }

    @Test
    @DisplayName("no position in time is a timeout")
    void noFixInTime() {
        assertThatThrownBy(() -> location.read(FINE, Duration.ofSeconds(1)))
                .isInstanceOf(LocationPort.TimedOut.class);
    }

    @Test
    @DisplayName("a watch hears each move, and losing the provider is heard as lost")
    void watches() throws InterruptedException {
        Heard heard = new Heard();
        LocationWatch watch = location.watch(FINE, heard);
        try {
            providers.placeAt(52.5163, 13.3777, 34.0);
            assertThat(heard.next()).isEqualTo("moved 52.5163");
            providers.placeAt(48.8584, 2.2945, 35.0);
            assertThat(heard.next()).isEqualTo("moved 48.8584");

            providers.disableProviders();

            assertThat(heard.next()).isEqualTo("lost location is off");
        } finally {
            watch.stop();
        }
    }
}
