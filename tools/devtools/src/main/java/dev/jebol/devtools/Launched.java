package dev.jebol.devtools;

import java.util.List;

record Launched(String mainClass, List<String> options, List<String> optionsOnMac, List<String> optionsWhenTyped) {

    static Launched app(AppDeclaration declaration) {
        return new Launched(DesktopPackage.MAIN_CLASS, LaunchProperties.list(declaration),
                List.of(PackageMac.MAC_GESTURES_EXPORTED, "-Xdock:name=" + declaration.title(),
                        "-Xdock:icon=" + LaunchProperties.APP_FOLDER + "/" + DesktopPackage.APP_ICON_FILE),
                List.of("-Djebol.started=typed"));
    }
}
