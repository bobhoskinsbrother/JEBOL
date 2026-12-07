package org.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppThatReadsLocationDeclaresItTest {

    private static final String ENTRY = """
            [Desktop Entry]
            Type=Application
            Name=Notes
            Exec=/opt/notes/bin/Notes
            """;

    @TempDir
    Path directory;

    private AppDeclaration declaredWith(String uses) {
        AppReb.Reading reading = AppReb.read(ATestApp.smallestIn(directory)
                .withAppReb(ATestApp.SMALLEST_APP_REB + uses).directory());
        assertThat(reading).isInstanceOf(AppReb.Declared.class);
        return ((AppReb.Declared) reading).declaration();
    }

    @Test
    @DisplayName("location with a sentence declares location while in use")
    void locationIsInUse() {
        assertThat(declaredWith("""
                uses: [location "Notes tags a note with where you wrote it"]
                """).uses()).containsExactly(Map.entry(Service.LOCATION, "Notes tags a note with where you wrote it"));
    }

    @Test
    @DisplayName("location always with a sentence declares location always, beside the services after it")
    void locationAlways() {
        assertThat(declaredWith("""
                uses: [
                    location always "Runs keeps your route with the screen off"
                    notifications "Runs says when you pass a mile"
                ]
                """).uses()).containsExactly(
                Map.entry(Service.LOCATION_ALWAYS, "Runs keeps your route with the screen off"),
                Map.entry(Service.NOTIFICATIONS, "Runs says when you pass a mile"));
    }

    @Test
    @DisplayName("Android is asked for coarse and fine location, and background location only for always")
    void androidPermissions() {
        assertThat(PackageAndroid.permissions(Map.of(Service.LOCATION, "why")))
                .contains("android.permission.ACCESS_COARSE_LOCATION")
                .contains("android.permission.ACCESS_FINE_LOCATION")
                .doesNotContain("ACCESS_BACKGROUND_LOCATION");
        assertThat(PackageAndroid.permissions(Map.of(Service.LOCATION_ALWAYS, "why")))
                .contains("android.permission.ACCESS_BACKGROUND_LOCATION");
    }

    @Test
    @DisplayName("each Android permission is asked once, though two services name it")
    void androidPermissionsOnce() {
        String permissions = PackageAndroid.permissions(Map.of(Service.LOCATION, "why",
                Service.LOCATION_ALWAYS, "why always"));
        assertThat(permissions.split("ACCESS_FINE_LOCATION", -1)).hasSize(2);
    }

    @Test
    @DisplayName("the Mac bundle says why for in use, and for fine after coarse, with the sentence")
    void macInUse() {
        assertThat(PackageMac.usageStrings(Map.of(Service.LOCATION, "Notes tags a note")))
                .contains("""
                        <key>NSLocationWhenInUseUsageDescription</key>
                          <string>Notes tags a note</string>""")
                .contains("<key>NSLocationTemporaryUsageDescriptionDictionary</key>")
                .contains("<key>" + Service.FINE_LOCATION_PURPOSE + "</key>")
                .doesNotContain("NSLocationAlwaysAndWhenInUseUsageDescription");
    }

    @Test
    @DisplayName("the Mac bundle says why for always only when always is declared")
    void macAlways() {
        assertThat(PackageMac.usageStrings(Map.of(Service.LOCATION_ALWAYS, "Runs keeps your route")))
                .contains("<key>NSLocationWhenInUseUsageDescription</key>")
                .contains("""
                        <key>NSLocationAlwaysAndWhenInUseUsageDescription</key>
                          <string>Runs keeps your route</string>""");
    }

    @Test
    @DisplayName("the Linux desktop entry carries the sentence as the reason GNOME's prompt shows")
    void linuxReason() {
        assertThat(PackageDeb.desktopEntryFor(ENTRY, Map.of(Service.LOCATION, "Notes tags a note")))
                .endsWith("X-Geoclue-Reason=Notes tags a note\n");
    }

    @Test
    @DisplayName("an app that does not read location has no reason in its desktop entry")
    void linuxNoReason() {
        assertThat(PackageDeb.desktopEntryFor(ENTRY, Map.of(Service.CAMERA, "Notes takes photos")))
                .isEqualTo(ENTRY);
    }
}
