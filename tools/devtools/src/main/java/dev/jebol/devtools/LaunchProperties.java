package dev.jebol.devtools;

import java.util.ArrayList;
import java.util.List;

final class LaunchProperties {

    static final String APP_FOLDER = "$APPDIR";

    private LaunchProperties() {
    }

    static List<String> list(AppDeclaration declaration) {
        List<String> properties = new ArrayList<>(List.of(
                "--enable-native-access=ALL-UNNAMED",
                "-Djebol.packaged=" + declaration.identity(),
                "-Djebol.carried=" + APP_FOLDER + "/" + DesktopPackage.CARRIED_FOLDER,
                "-Djebol.icon=" + APP_FOLDER + "/" + DesktopPackage.APP_ICON_FILE));
        declaration.declaredColour().ifPresent(colour -> properties.add("-Djebol.colour=" + colour.tuple()));
        properties.add("-Djebol.look=" + declaration.look().word());
        properties.add("-Djebol.files=" + declaration.files().word());
        properties.add("-Djebol.entry=" + declaration.entry());
        return properties;
    }
}
