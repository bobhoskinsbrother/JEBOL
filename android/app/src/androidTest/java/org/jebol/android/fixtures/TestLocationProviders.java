package org.jebol.android.fixtures;

import android.Manifest;
import android.app.UiAutomation;
import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.location.provider.ProviderProperties;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

public final class TestLocationProviders implements AutoCloseable {

    private static final List<String> PROVIDERS = List.of(
            LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER);

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
    private final LocationManager manager = context.getSystemService(LocationManager.class);

    private TestLocationProviders() {
    }

    public static TestLocationProviders takeOver() {
        TestLocationProviders providers = new TestLocationProviders();
        providers.grantEverything();
        return providers;
    }

    private void grantEverything() {
        String app = context.getPackageName();
        automation.grantRuntimePermission(app, Manifest.permission.ACCESS_COARSE_LOCATION);
        automation.grantRuntimePermission(app, Manifest.permission.ACCESS_FINE_LOCATION);
        automation.grantRuntimePermission(app, Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        shell("appops set " + app + " android:mock_location allow");
        switchLocation(true);
        for (String provider : PROVIDERS) {
            manager.addTestProvider(provider, new ProviderProperties.Builder().build());
            manager.setTestProviderEnabled(provider, true);
        }
    }

    public void placeAt(double latitude, double longitude, double altitude) {
        for (String provider : PROVIDERS) {
            Location here = new Location(provider);
            here.setLatitude(latitude);
            here.setLongitude(longitude);
            here.setAltitude(altitude);
            here.setAccuracy(12.5f);
            here.setTime(System.currentTimeMillis());
            here.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            manager.setTestProviderLocation(provider, here);
        }
    }

    public void disableProviders() {
        PROVIDERS.forEach(provider -> manager.setTestProviderEnabled(provider, false));
    }

    public void switchLocation(boolean on) {
        shell("cmd location set-location-enabled " + on);
    }

    @Override
    public void close() {
        PROVIDERS.forEach(manager::removeTestProvider);
        switchLocation(true);
        shell("appops set " + context.getPackageName() + " android:mock_location default");
    }

    private void shell(String command) {
        try (ParcelFileDescriptor answered = automation.executeShellCommand(command);
             FileInputStream read = new FileInputStream(answered.getFileDescriptor())) {
            read.readAllBytes();
        } catch (IOException unanswered) {
            throw new UncheckedIOException(unanswered);
        }
    }
}
