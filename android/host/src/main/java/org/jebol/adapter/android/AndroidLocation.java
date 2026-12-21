package org.jebol.adapter.android;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.CancellationSignal;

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
import java.util.Arrays;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class AndroidLocation implements LocationPort {

    private static final String FINE = Manifest.permission.ACCESS_FINE_LOCATION;
    private static final String COARSE = Manifest.permission.ACCESS_COARSE_LOCATION;
    private static final String BACKGROUND = Manifest.permission.ACCESS_BACKGROUND_LOCATION;
    private static final String LOCATION_IS_OFF = "location is off";
    private static final Duration MOVES_EVERY = Duration.ofSeconds(1);

    private final Context context;
    private final Optional<ActivityRequests> requests;
    private final Executor deliveries = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "jebol-location"));

    public AndroidLocation(Context context, Optional<ActivityRequests> requests) {
        this.context = context;
        this.requests = requests;
    }

    @Override
    public Position read(LocationRequest asked, Duration timeout) {
        LocationManager manager = manager();
        LocationPrecision allowed = requireAllowed(asked);
        CompletableFuture<Location> fix = new CompletableFuture<>();
        CancellationSignal cancelled = new CancellationSignal();
        try {
            manager.getCurrentLocation(providerFor(manager, allowed), cancelled, deliveries, fix::complete);
            Location found = fix.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (found == null) {
                throw new TimedOut();
            }
            return positionOf(found, allowed);
        } catch (SecurityException revoked) {
            throw new RefusedByUser();
        } catch (TimeoutException late) {
            cancelled.cancel();
            throw new TimedOut();
        } catch (ExecutionException failed) {
            throw new Unreachable(LOCATION_IS_OFF);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            cancelled.cancel();
            throw new TimedOut();
        }
    }

    @Override
    public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
        LocationManager manager = manager();
        LocationPrecision allowed = requireAllowed(asked);
        LocationListener listener = new LocationListener() {

            @Override
            public void onLocationChanged(Location location) {
                moves.moved(positionOf(location, allowed));
            }

            @Override
            public void onProviderDisabled(String provider) {
                moves.lost(LOCATION_IS_OFF);
            }
        };
        try {
            manager.requestLocationUpdates(providerFor(manager, allowed),
                    LocationUpdates.every(MOVES_EVERY), deliveries, listener);
        } catch (SecurityException revoked) {
            throw new RefusedByUser();
        }
        return () -> manager.removeUpdates(listener);
    }

    private LocationManager manager() {
        LocationManager manager = context.getSystemService(LocationManager.class);
        if (manager == null || !manager.isLocationEnabled()) {
            throw new Unreachable(LOCATION_IS_OFF);
        }
        return manager;
    }

    private LocationPrecision requireAllowed(LocationRequest asked) {
        if (!isDeclared(COARSE)) {
            throw new Unreachable("the app does not list location under uses in its app.reb");
        }
        if (asked.always() && !isDeclared(BACKGROUND)) {
            throw new Unreachable("the app does not list location always under uses in its app.reb");
        }
        boolean wantsFine = asked.precision() == LocationPrecision.FINE;
        if (wantsFine ? !isGranted(FINE) : !isAnyGranted()) {
            ask(wantsFine ? new String[] {FINE, COARSE} : new String[] {COARSE});
        }
        if (!isAnyGranted()) {
            throw new RefusedByUser();
        }
        if (asked.always() && !isGranted(BACKGROUND)) {
            ask(new String[] {BACKGROUND});
        }
        return wantsFine && isGranted(FINE) ? LocationPrecision.FINE : LocationPrecision.COARSE;
    }

    private void ask(String[] permissions) {
        if (requests.isPresent()) {
            requests.get().requestPermissions(permissions);
        } else if (!isAnyGranted()) {
            throw new Unreachable("no screen of the app's is open to ask the user to allow location");
        }
    }

    private boolean isAnyGranted() {
        return isGranted(COARSE) || isGranted(FINE);
    }

    private boolean isGranted(String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isDeclared(String permission) {
        try {
            String[] requested = context.getPackageManager().getPackageInfo(context.getPackageName(),
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS)).requestedPermissions;
            return requested != null && Arrays.asList(requested).contains(permission);
        } catch (PackageManager.NameNotFoundException unknown) {
            return false;
        }
    }

    private static String providerFor(LocationManager manager, LocationPrecision allowed) {
        if (manager.hasProvider(LocationManager.FUSED_PROVIDER)
                && manager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
            return LocationManager.FUSED_PROVIDER;
        }
        String wanted = allowed == LocationPrecision.FINE ? LocationManager.GPS_PROVIDER
                : LocationManager.NETWORK_PROVIDER;
        if (manager.isProviderEnabled(wanted)) {
            return wanted;
        }
        if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            return LocationManager.GPS_PROVIDER;
        }
        throw new Unreachable(LOCATION_IS_OFF);
    }

    static Position positionOf(Location location, LocationPrecision allowed) {
        OptionalDouble altitude = location.hasAltitude() ? OptionalDouble.of(location.getAltitude())
                : OptionalDouble.empty();
        return new Position(location.getLatitude(), location.getLongitude(),
                location.hasAccuracy() ? location.getAccuracy() : 0.0, altitude,
                ZonedDateTime.ofInstant(Instant.ofEpochMilli(location.getTime()), ZoneId.systemDefault()), allowed);
    }
}
