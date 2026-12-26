package dev.jebol.devtools;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public record PlaceToRun(boolean web, boolean android, boolean ios, Optional<String> screen, Optional<String> port,
                         Optional<String> debugPort, boolean withEditor, Optional<String> device) {

    public Platform choose(boolean release) {
        Map<String, Platform> places = new LinkedHashMap<>();
        if (web) {
            places.put("--web", Platform.WEB);
        }
        if (android) {
            places.put("--android", Platform.ANDROID);
        }
        if (ios) {
            places.put("--ios", Platform.IOS);
        }
        if (screen.isPresent()) {
            places.put("--screen", Platform.runningHere());
        }
        if (places.size() > 1) {
            throw new PackagingRefused("the app runs in one place at a time, and "
                    + String.join(" and ", places.keySet()) + " each name one");
        }
        Platform place = places.values().stream().findFirst().orElseGet(Platform::runningHere);
        boolean onDevice = place == Platform.ANDROID || place == Platform.IOS;
        if (device.isPresent() && !onDevice) {
            throw new PackagingRefused(
                    "--device names a phone for --android or a simulator for --ios, and neither was given");
        }
        if (withEditor && (onDevice || web || debugPort.isEmpty())) {
            throw new PackagingRefused("--with-editor is for an app that runs here, with a --debug-port");
        }
        if (onDevice && release) {
            throw new PackagingRefused("a release build takes no files from here, so "
                    + String.join("", places.keySet()) + " goes without jebol.release");
        }
        return place;
    }
}
