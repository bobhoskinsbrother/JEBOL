package org.jebol.adapter.host;

import org.jebol.adapter.dbus.DBusConnection;
import org.jebol.adapter.dbus.DBusVariant;
import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

public final class GeoClueLocation implements LocationPort {

    public static final String GEOCLUE = "org.freedesktop.GeoClue2";
    public static final String MANAGER_PATH = "/org/freedesktop/GeoClue2/Manager";
    public static final String MANAGER = "org.freedesktop.GeoClue2.Manager";
    public static final String CLIENT = "org.freedesktop.GeoClue2.Client";
    public static final String LOCATION = "org.freedesktop.GeoClue2.Location";
    public static final String PROPERTIES = "org.freedesktop.DBus.Properties";
    public static final long CITY_LEVEL = 4;
    public static final long EXACT_LEVEL = 8;

    private static final String SYSTEM_BUS_UNLESS_TOLD = "unix:path=/var/run/dbus/system_bus_socket";
    private static final String LOCATION_IS_OFF = "location is off";
    private static final String SWITCHED_OFF_SAYS = "Geolocation disabled";
    private static final double ALTITUDE_UNKNOWN_BELOW = -1e300;

    private final Optional<String> desktopId;
    private final Supplier<DBusConnection> systemBus;

    public GeoClueLocation(Optional<String> desktopId, Supplier<DBusConnection> systemBus) {
        this.desktopId = desktopId;
        this.systemBus = systemBus;
    }

    public static GeoClueLocation forLaunch(Optional<String> desktopId, Map<String, String> environment) {
        String system = Optional.ofNullable(environment.get("DBUS_SYSTEM_BUS_ADDRESS")).orElse(SYSTEM_BUS_UNLESS_TOLD);
        return new GeoClueLocation(desktopId, () -> DBusConnection.open(system));
    }

    @Override
    public Position read(LocationRequest asked, Duration timeout) {
        CompletableFuture<Position> first = new CompletableFuture<>();
        Session session = start(asked, new LocationMoves() {

            @Override
            public void moved(Position position) {
                first.complete(position);
            }

            @Override
            public void lost(String because) {
                first.completeExceptionally(new Unreachable(because));
            }
        });
        try {
            return first.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            throw new TimedOut();
        } catch (ExecutionException failed) {
            throw failed.getCause() instanceof RuntimeException runtime ? runtime : new Unreachable(LOCATION_IS_OFF);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TimedOut();
        } finally {
            session.stop();
        }
    }

    @Override
    public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
        return start(asked, moves)::stop;
    }

    private Session start(LocationRequest asked, LocationMoves moves) {
        String app = desktopId.orElseThrow(() -> new Unreachable(
                "a packaged app is needed: GeoClue gives location only to an app it can name"));
        DBusConnection bus = connectToGeoClue();
        try {
            long available = number(property(bus, MANAGER_PATH, MANAGER, "AvailableAccuracyLevel"));
            if (available == 0) {
                throw new Unreachable(LOCATION_IS_OFF);
            }
            String client = (String) bus.call(GEOCLUE, MANAGER_PATH, MANAGER, "CreateClient", "", List.of()).getFirst();
            setProperty(bus, client, "DesktopId", DBusVariant.ofString(app));
            setProperty(bus, client, "RequestedAccuracyLevel",
                    new DBusVariant("u", asked.precision() == LocationPrecision.FINE ? EXACT_LEVEL : CITY_LEVEL));
            LocationPrecision allowed = available < EXACT_LEVEL ? LocationPrecision.COARSE : asked.precision();
            Session session = new Session(bus, client);
            bus.hear(CLIENT, "LocationUpdated", updated -> {
                if (updated.path().filter(client::equals).isPresent()) {
                    moves.moved(positionAt(bus, (String) updated.body().get(1), allowed));
                }
            });
            bus.hear(PROPERTIES, "PropertiesChanged", changed -> {
                if (changed.path().filter(client::equals).isPresent() && isNoLongerActive(changed.body())) {
                    moves.lost(LOCATION_IS_OFF);
                }
            });
            try {
                bus.call(GEOCLUE, client, CLIENT, "Start", "", List.of());
            } catch (DBusConnection.Failure refused) {
                throw refused.getMessage().contains(SWITCHED_OFF_SAYS) ? new Unreachable(LOCATION_IS_OFF)
                        : new RefusedByUser();
            }
            return session;
        } catch (RuntimeException failed) {
            bus.close();
            throw failed;
        }
    }

    private DBusConnection connectToGeoClue() {
        try {
            DBusConnection bus = systemBus.get();
            if (!bus.isNameOwned(GEOCLUE) && !canStart(bus)) {
                bus.close();
                throw new Unreachable(LOCATION_IS_OFF + ": GeoClue is not on this system");
            }
            return bus;
        } catch (RuntimeException unreached) {
            if (unreached instanceof Unreachable unreachable) {
                throw unreachable;
            }
            throw new Unreachable(LOCATION_IS_OFF + ": the system bus cannot be reached");
        }
    }

    private static boolean canStart(DBusConnection bus) {
        List<?> activatable = (List<?>) bus.call(DBusConnection.BUS_NAME, "/org/freedesktop/DBus",
                DBusConnection.BUS_NAME, "ListActivatableNames", "", List.of()).getFirst();
        return activatable.contains(GEOCLUE);
    }

    private static Position positionAt(DBusConnection bus, String location, LocationPrecision allowed) {
        double altitude = (Double) property(bus, location, LOCATION, "Altitude");
        List<?> timestamp = (List<?>) property(bus, location, LOCATION, "Timestamp");
        Instant taken = Instant.ofEpochSecond(number(timestamp.get(0)), number(timestamp.get(1)) * 1000);
        return new Position((Double) property(bus, location, LOCATION, "Latitude"),
                (Double) property(bus, location, LOCATION, "Longitude"),
                (Double) property(bus, location, LOCATION, "Accuracy"),
                altitude < ALTITUDE_UNKNOWN_BELOW ? OptionalDouble.empty() : OptionalDouble.of(altitude),
                ZonedDateTime.ofInstant(taken, ZoneId.systemDefault()), allowed);
    }

    private static boolean isNoLongerActive(List<?> body) {
        return body.size() > 1 && body.get(0).equals(CLIENT) && body.get(1) instanceof Map<?, ?> changed
                && changed.get("Active") instanceof DBusVariant active && Boolean.FALSE.equals(active.value());
    }

    private static Object property(DBusConnection bus, String path, String interfaceName, String name) {
        Object answered = bus.call(GEOCLUE, path, PROPERTIES, "Get", "ss", List.of(interfaceName, name)).getFirst();
        return answered instanceof DBusVariant variant ? variant.value() : answered;
    }

    private static void setProperty(DBusConnection bus, String client, String name, DBusVariant value) {
        bus.call(GEOCLUE, client, PROPERTIES, "Set", "ssv", List.of(CLIENT, name, value));
    }

    private static long number(Object value) {
        return ((Number) value).longValue();
    }

    private record Session(DBusConnection bus, String client) {

        void stop() {
            try {
                bus.call(GEOCLUE, client, CLIENT, "Stop", "", List.of());
                bus.call(GEOCLUE, MANAGER_PATH, MANAGER, "DeleteClient", "o", List.of(client));
            } catch (RuntimeException alreadyGone) {
                bus.close();
                return;
            }
            bus.close();
        }
    }
}
