package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AnIosAppDeclaresWhatItUsesTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("location while in use asks iOS with the app's sentence, and keeps no background location")
    void locationWhileInUse() {
        Map<Service, String> uses = Map.of(Service.LOCATION, "Notes tags a note with where you wrote it");

        assertThat(PackageIos.usageStrings(uses).lines()).containsExactly(
                "  <key>NSLocationWhenInUseUsageDescription</key>",
                "  <string>Notes tags a note with where you wrote it</string>");
        assertThat(PackageIos.backgroundModes(uses)).isEqualTo("    <string>fetch</string>");
    }

    @Test
    @DisplayName("location always asks for both of iOS's location strings and keeps location in the background")
    void locationAlways() {
        Map<Service, String> uses = Map.of(Service.LOCATION_ALWAYS, "Runs keeps your route");

        assertThat(PackageIos.usageStrings(uses))
                .contains("<key>NSLocationWhenInUseUsageDescription</key>")
                .contains("<key>NSLocationAlwaysAndWhenInUseUsageDescription</key>");
        assertThat(PackageIos.backgroundModes(uses).lines()).containsExactly(
                "    <string>fetch</string>",
                "    <string>location</string>");
    }

    @Test
    @DisplayName("the camera's sentence is escaped for the plist, and notifications and alarms need no string on iOS")
    void cameraEscapedAndNotificationsNeedNone() {
        Map<Service, String> uses = new LinkedHashMap<>();
        uses.put(Service.NOTIFICATIONS, "Reminds you");
        uses.put(Service.ALARM, "Wakes you");
        uses.put(Service.CAMERA, "Films <you> & yours");

        assertThat(PackageIos.usageStrings(uses).lines()).containsExactly(
                "  <key>NSCameraUsageDescription</key>",
                "  <string>Films &lt;you&gt; &amp; yours</string>");
    }

    @Test
    @DisplayName("a string two services share is written once, with the first service's sentence")
    void sharedKeyOnce() {
        Map<Service, String> uses = new LinkedHashMap<>();
        uses.put(Service.LOCATION, "first");
        uses.put(Service.LOCATION_ALWAYS, "second");

        String strings = PackageIos.usageStrings(uses);

        assertThat(strings.split("NSLocationWhenInUseUsageDescription", -1)).hasSize(2);
        assertThat(strings).contains("<string>first</string>");
    }

    @Test
    @DisplayName("each home-screen icon is written at its size, opaque, its transparent parts the app's colour")
    void iconsAreOpaqueAtEachSize() throws IOException {
        BufferedImage seeThrough = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB);

        PackageIos.writeIcons(seeThrough, new Colour(0, 120, 215), directory);

        Map<String, Integer> sizes = Map.of("AppIcon60x60@2x.png", 120, "AppIcon60x60@3x.png", 180,
                "AppIcon76x76@2x~ipad.png", 152, "AppIcon83.5x83.5@2x~ipad.png", 167);
        for (Map.Entry<String, Integer> icon : sizes.entrySet()) {
            BufferedImage written = ImageIO.read(directory.resolve(icon.getKey()).toFile());
            assertThat(written.getWidth()).as(icon.getKey()).isEqualTo(icon.getValue());
            assertThat(written.getColorModel().hasAlpha()).as(icon.getKey()).isFalse();
            assertThat(written.getRGB(icon.getValue() / 2, icon.getValue() / 2) & 0xFFFFFF).isEqualTo(0x0078D7);
        }
    }

    @Test
    @DisplayName("the team is read from ios-signing.properties, the export method defaulting to release testing")
    void signingFromTheFile() throws IOException {
        Files.writeString(directory.resolve(IosSigning.FILE), "team = ABCDE12345\n");

        assertThat(IosSigning.read(directory, Map.of()))
                .contains(new IosSigning("ABCDE12345", "release-testing"));
    }

    @Test
    @DisplayName("the environment's team and export method win over the file's")
    void signingFromTheEnvironment() throws IOException {
        Files.writeString(directory.resolve(IosSigning.FILE), "team = ABCDE12345\nexportMethod = debugging\n");

        assertThat(IosSigning.read(directory, Map.of(IosSigning.TEAM_VARIABLE, "ZYXWV98765",
                IosSigning.EXPORT_METHOD_VARIABLE, "app-store-connect")))
                .contains(new IosSigning("ZYXWV98765", "app-store-connect"));
    }

    @Test
    @DisplayName("with no team named anywhere there is no signing, and a blank one is none")
    void noTeamNoSigning() throws IOException {
        assertThat(IosSigning.read(directory, Map.of())).isEmpty();

        Files.writeString(directory.resolve(IosSigning.FILE), "team =   \n");

        assertThat(IosSigning.read(directory, Map.of())).isEmpty();
    }
}
