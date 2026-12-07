package org.jebol.devtools;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public enum Service {
    NOTIFICATIONS(List.of("android.permission.POST_NOTIFICATIONS"), List.of()),
    LOCATION(List.of("android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION"),
            List.of("NSLocationWhenInUseUsageDescription")),
    LOCATION_ALWAYS(List.of("android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION"),
            List.of("NSLocationWhenInUseUsageDescription", "NSLocationAlwaysAndWhenInUseUsageDescription")),
    CAMERA(List.of("android.permission.CAMERA"), List.of("NSCameraUsageDescription")),
    FOREGROUND_SERVICE(List.of("android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE", "android.permission.POST_NOTIFICATIONS"),
            List.of()),
    ALARM(List.of("android.permission.SCHEDULE_EXACT_ALARM"), List.of());

    public static final String FINE_LOCATION_PURPOSE = "JebolFineLocation";

    private final List<String> androidPermissions;
    private final List<String> macUsageKeys;

    Service(List<String> androidPermissions, List<String> macUsageKeys) {
        this.androidPermissions = androidPermissions;
        this.macUsageKeys = macUsageKeys;
    }

    public String word() {
        return this == LOCATION_ALWAYS ? "location always" : name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public List<String> androidPermissions() {
        return androidPermissions;
    }

    public List<String> macUsageKeys() {
        return macUsageKeys;
    }

    public boolean readsLocation() {
        return this == LOCATION || this == LOCATION_ALWAYS;
    }

    public static Optional<Service> named(String words) {
        return Arrays.stream(values()).filter(service -> service.word().equals(words)).findFirst();
    }
}
