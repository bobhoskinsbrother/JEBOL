package org.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ALinuxAppThatNotifiesIsStartedByDBusTest {

    private static final String ENTRY = """
            [Desktop Entry]
            Type=Application
            Name=Notes
            Exec=/opt/com.example.notes/bin/notes
            """;

    @Test
    @DisplayName("an app that uses notifications has a desktop entry GNOME starts over D-Bus")
    void activatable() {
        assertThat(PackageDeb.desktopEntryFor(ENTRY, Map.of(Service.NOTIFICATIONS, "Notes reminds you")))
                .isEqualTo(ENTRY + "DBusActivatable=true\n");
    }

    @Test
    @DisplayName("an app that does not is left as its author wrote it")
    void notActivatable() {
        assertThat(PackageDeb.desktopEntryFor(ENTRY, Map.of(Service.CAMERA, "Notes takes photos"))).isEqualTo(ENTRY);
    }

    @Test
    @DisplayName("an entry its author already made activatable is not given the line twice, and one without a last newline gets one")
    void alreadyActivatable() {
        String written = ENTRY + "DBusActivatable=true";
        assertThat(PackageDeb.desktopEntryFor(written, Map.of(Service.NOTIFICATIONS, "Notes reminds you")))
                .isEqualTo(written);
        assertThat(PackageDeb.desktopEntryFor(ENTRY.strip(), Map.of(Service.NOTIFICATIONS, "Notes reminds you")))
                .isEqualTo(ENTRY + "DBusActivatable=true\n");
    }

    @Test
    @DisplayName("the D-Bus service is named for the identity and starts the app's launcher")
    void service() {
        assertThat(PackageDeb.dbusServiceFor("com.example.notes", "/opt/com.example.notes/bin/notes")).isEqualTo("""
                [D-BUS Service]
                Name=com.example.notes
                Exec=/opt/com.example.notes/bin/notes
                """);
    }

    @Test
    @DisplayName("a project whose postinst predates notifications is refused, saying what to add")
    void oldPostinst() {
        assertThatThrownBy(() -> PackageDeb.requireDBusServiceInstalled("xdg-desktop-menu install --novendor x"))
                .hasMessageContaining("linux/postinst")
                .hasMessageContaining("dbus-1/services");
        PackageDeb.requireDBusServiceInstalled("install -D -m 644 x /usr/share/dbus-1/services/x.service");
    }
}
