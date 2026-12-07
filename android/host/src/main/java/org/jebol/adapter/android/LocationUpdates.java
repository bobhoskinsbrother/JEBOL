package org.jebol.adapter.android;

import android.location.LocationRequest;

import java.time.Duration;

final class LocationUpdates {

    private LocationUpdates() {
    }

    static LocationRequest every(Duration interval) {
        return new LocationRequest.Builder(interval.toMillis()).setMinUpdateIntervalMillis(0).build();
    }
}
