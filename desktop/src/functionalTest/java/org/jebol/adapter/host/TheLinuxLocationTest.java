package org.jebol.adapter.host;

import org.jebol.adapter.dbus.APrivateSessionBus;
import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusMessage;
import org.jebol.adapter.dbus.DBusVariant;
import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "location on Linux is GeoClue's, over D-Bus")
class TheLinuxLocationTest {

    private static final String APP = "org.jebol.example.notes";
    private static final String CLIENT_PATH = "/org/freedesktop/GeoClue2/Client/1";
    private static final String LOCATION_PATH = "/org/freedesktop/GeoClue2/Client/1/Location/0";
    private static final LocationRequest COARSE = new LocationRequest(LocationPrecision.COARSE, false);
    private static final LocationRequest FINE = new LocationRequest(LocationPrecision.FINE, false);
    private static final Duration LONG_ENOUGH = Duration.ofSeconds(10);

    private APrivateSessionBus bus;

    @BeforeEach
    void startBus() {
        bus = APrivateSessionBus.start();
    }

    @AfterEach
    void stopBus() {
        bus.close();
    }

    private static final class AFakeGeoClue {

        private final DBusConnection connection;
        private final BlockingQueue<String> calls = new LinkedBlockingQueue<>();
        private final Map<String, Object> clientProperties = new ConcurrentHashMap<>();
        private final Map<String, Object> locationProperties = new ConcurrentHashMap<>();
        private volatile long availableLevel = GeoClueLocation.EXACT_LEVEL;
        private volatile Optional<String> startRefusal = Optional.empty();
        private volatile boolean reportsOnStart = true;

        private AFakeGeoClue(DBusConnection connection) {
            this.connection = connection;
            placeAt(52.5163, 13.3777, 25.0, 34.0);
        }

        void placeAt(double latitude, double longitude, double accuracy, double altitude) {
            locationProperties.put("Latitude", new DBusVariant("d", latitude));
            locationProperties.put("Longitude", new DBusVariant("d", longitude));
            locationProperties.put("Accuracy", new DBusVariant("d", accuracy));
            locationProperties.put("Altitude", new DBusVariant("d", altitude));
            locationProperties.put("Timestamp", new DBusVariant("(tu)", List.of(1796640669L, 500L)));
        }

        void reportMove() {
            connection.emit(CLIENT_PATH, GeoClueLocation.CLIENT, "LocationUpdated", "oo", List.of("/", LOCATION_PATH));
        }

        void deactivate() {
            connection.emit(CLIENT_PATH, GeoClueLocation.PROPERTIES, "PropertiesChanged", "sa{sv}as",
                    List.of(GeoClueLocation.CLIENT, Map.of("Active", DBusVariant.ofBoolean(false)), List.of()));
        }

        String nextCall() throws InterruptedException {
            return Optional.ofNullable(calls.poll(10, TimeUnit.SECONDS)).orElse("no call");
        }

        private DBusConnection.Reply answer(String path, DBusMessage call) {
            String member = call.member().orElse("");
            calls.add(member);
            return switch (member) {
                case "CreateClient" -> new DBusConnection.Reply("o", List.of(CLIENT_PATH));
                case "Get" -> new DBusConnection.Reply("v", List.of(propertyAt(path, (String) call.body().get(1))));
                case "Set" -> {
                    clientProperties.put((String) call.body().get(1), ((DBusVariant) call.body().get(2)).value());
                    yield DBusConnection.Reply.nothing();
                }
                case "Start" -> {
                    startRefusal.ifPresent(refusal -> {
                        throw new DBusConnection.Failure("org.freedesktop.DBus.Error.AccessDenied", refusal);
                    });
                    if (reportsOnStart) {
                        Thread.ofVirtual().start(this::reportMove);
                    }
                    yield DBusConnection.Reply.nothing();
                }
                default -> DBusConnection.Reply.nothing();
            };
        }

        private DBusVariant propertyAt(String path, String name) {
            if (path.equals(GeoClueLocation.MANAGER_PATH)) {
                return new DBusVariant("u", availableLevel);
            }
            return (DBusVariant) locationProperties.get(name);
        }
    }

    private AFakeGeoClue geoClue() {
        AFakeGeoClue service = new AFakeGeoClue(bus.connect());
        service.connection.serve(GeoClueLocation.MANAGER_PATH, GeoClueLocation.MANAGER,
                call -> service.answer(GeoClueLocation.MANAGER_PATH, call));
        service.connection.serve(GeoClueLocation.MANAGER_PATH, GeoClueLocation.PROPERTIES,
                call -> service.answer(GeoClueLocation.MANAGER_PATH, call));
        service.connection.serve(CLIENT_PATH, GeoClueLocation.CLIENT, call -> service.answer(CLIENT_PATH, call));
        service.connection.serve(CLIENT_PATH, GeoClueLocation.PROPERTIES, call -> service.answer(CLIENT_PATH, call));
        service.connection.serve(LOCATION_PATH, GeoClueLocation.PROPERTIES,
                call -> service.answer(LOCATION_PATH, call));
        assertThat(service.connection.takeName(GeoClueLocation.GEOCLUE)).isTrue();
        return service;
    }

    private GeoClueLocation locationFor(Optional<String> app) {
        return new GeoClueLocation(app, bus::connect);
    }

    private GeoClueLocation forTheApp() {
        return locationFor(Optional.of(APP));
    }

    @Test
    @DisplayName("read gives the position GeoClue reports, asked for as the app, at city level for coarse")
    void readGivesPosition() {
        AFakeGeoClue geoClue = geoClue();
        Position here = forTheApp().read(COARSE, LONG_ENOUGH);
        assertThat(here.latitude()).isEqualTo(52.5163);
        assertThat(here.longitude()).isEqualTo(13.3777);
        assertThat(here.accuracy()).isEqualTo(25.0);
        assertThat(here.altitude()).hasValue(34.0);
        assertThat(here.time().toInstant().getEpochSecond()).isEqualTo(1796640669L);
        assertThat(here.precision()).isEqualTo(LocationPrecision.COARSE);
        assertThat(geoClue.clientProperties).containsEntry("DesktopId", APP)
                .containsEntry("RequestedAccuracyLevel", GeoClueLocation.CITY_LEVEL);
    }

    @Test
    @DisplayName("fine asks GeoClue for exact level, and is fine when the user's setting allows exact")
    void fineAsksExact() {
        AFakeGeoClue geoClue = geoClue();
        assertThat(forTheApp().read(FINE, LONG_ENOUGH).precision()).isEqualTo(LocationPrecision.FINE);
        assertThat(geoClue.clientProperties).containsEntry("RequestedAccuracyLevel", GeoClueLocation.EXACT_LEVEL);
    }

    @Test
    @DisplayName("fine when the user's setting allows only city level gives coarse, as GeoClue caps the level asked")
    void fineCappedAtCity() {
        AFakeGeoClue geoClue = geoClue();
        geoClue.availableLevel = GeoClueLocation.CITY_LEVEL;
        assertThat(forTheApp().read(FINE, LONG_ENOUGH).precision()).isEqualTo(LocationPrecision.COARSE);
    }

    @Test
    @DisplayName("an altitude GeoClue does not know is none")
    void unknownAltitude() {
        AFakeGeoClue geoClue = geoClue();
        geoClue.placeAt(1.0, 2.0, 25000.0, -Double.MAX_VALUE);
        assertThat(forTheApp().read(COARSE, LONG_ENOUGH).altitude()).isEmpty();
    }

    @Test
    @DisplayName("location switched off for the user is unreachable, saying location is off, and asks nothing")
    void switchedOff() throws InterruptedException {
        AFakeGeoClue geoClue = geoClue();
        geoClue.availableLevel = 0;
        assertThatThrownBy(() -> forTheApp().read(COARSE, LONG_ENOUGH))
                .isInstanceOf(LocationPort.Unreachable.class).hasMessageContaining("location is off");
        assertThat(geoClue.nextCall()).isEqualTo("Get");
        assertThat(geoClue.calls).doesNotContain("CreateClient");
    }

    @Test
    @DisplayName("GeoClue refusing to start because location is disabled is unreachable")
    void startRefusedAsDisabled() {
        AFakeGeoClue geoClue = geoClue();
        geoClue.startRefusal = Optional.of("Geolocation disabled for UID 1000");
        assertThatThrownBy(() -> forTheApp().read(COARSE, LONG_ENOUGH))
                .isInstanceOf(LocationPort.Unreachable.class).hasMessageContaining("location is off");
    }

    @Test
    @DisplayName("GeoClue refusing the app otherwise is the user's refusal")
    void startRefusedByTheAgent() {
        AFakeGeoClue geoClue = geoClue();
        geoClue.startRefusal = Optional.of("'org.jebol.example.notes' disallowed, no agent for UID 1000");
        assertThatThrownBy(() -> forTheApp().read(COARSE, LONG_ENOUGH)).isInstanceOf(LocationPort.RefusedByUser.class);
    }

    @Test
    @DisplayName("a bare script, which no desktop entry names, is unreachable, saying a packaged app is needed")
    void bareScript() {
        geoClue();
        assertThatThrownBy(() -> locationFor(Optional.empty()).read(COARSE, LONG_ENOUGH))
                .isInstanceOf(LocationPort.Unreachable.class).hasMessageContaining("a packaged app is needed");
    }

    @Test
    @DisplayName("a system with no GeoClue is unreachable, saying location is off")
    void noGeoClue() {
        assertThatThrownBy(() -> forTheApp().read(COARSE, LONG_ENOUGH))
                .isInstanceOf(LocationPort.Unreachable.class).hasMessageContaining("location is off");
    }

    @Test
    @DisplayName("no fix in the time asked is a timeout, and the client is stopped")
    void timeout() throws InterruptedException {
        AFakeGeoClue geoClue = geoClue();
        geoClue.reportsOnStart = false;
        assertThatThrownBy(() -> forTheApp().read(COARSE, Duration.ofMillis(300)))
                .isInstanceOf(LocationPort.TimedOut.class);
        String call;
        do {
            call = geoClue.nextCall();
        } while (!call.equals("Stop") && !call.equals("no call"));
        assertThat(call).isEqualTo("Stop");
    }

    @Test
    @DisplayName("a watch hears each move, hears the client deactivated as lost, and stop deletes the client")
    void watchHearsMoves() throws InterruptedException {
        AFakeGeoClue geoClue = geoClue();
        geoClue.reportsOnStart = false;
        BlockingQueue<String> heard = new LinkedBlockingQueue<>();
        LocationWatch watch = forTheApp().watch(FINE, new LocationMoves() {

            @Override
            public void moved(Position position) {
                heard.add("moved " + position.latitude());
            }

            @Override
            public void lost(String because) {
                heard.add("lost " + because);
            }
        });
        geoClue.reportMove();
        assertThat(heard.poll(10, TimeUnit.SECONDS)).isEqualTo("moved 52.5163");
        geoClue.placeAt(48.8584, 2.2945, 10.0, 35.0);
        geoClue.reportMove();
        assertThat(heard.poll(10, TimeUnit.SECONDS)).isEqualTo("moved 48.8584");
        geoClue.deactivate();
        assertThat(heard.poll(10, TimeUnit.SECONDS)).isEqualTo("lost location is off");
        watch.stop();
        String call;
        do {
            call = geoClue.nextCall();
        } while (!call.equals("DeleteClient") && !call.equals("no call"));
        assertThat(call).isEqualTo("DeleteClient");
    }
}
