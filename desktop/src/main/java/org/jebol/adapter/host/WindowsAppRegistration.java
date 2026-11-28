package org.jebol.adapter.host;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class WindowsAppRegistration {

    private static final String APP_USER_MODEL_IDS = "Software\\Classes\\AppUserModelId\\";
    private static final String CLASS_IDS = "Software\\Classes\\CLSID\\";
    private static final String LOCAL_SERVER = "\\LocalServer32";
    private static final String ACTIVATOR_SEED = "jebol:toast-activator:";
    private static final String DEFAULT_VALUE = "";

    private final String identity;
    private final String title;
    private final Path launcher;
    private final Optional<Path> icon;

    private WindowsAppRegistration(String identity, String title, Path launcher, Optional<Path> icon) {
        this.identity = identity;
        this.title = title;
        this.launcher = launcher;
        this.icon = icon;
    }

    public static WindowsAppRegistration of(String identity, String title, Path launcher, Optional<Path> icon) {
        return new WindowsAppRegistration(identity, title, launcher, icon);
    }

    public static String activatorFor(String identity) {
        UUID made = UUID.nameUUIDFromBytes((ACTIVATOR_SEED + identity).getBytes(StandardCharsets.UTF_8));
        return "{" + made.toString().toUpperCase(Locale.ROOT) + "}";
    }

    public List<RegistryValue> values() {
        String appKey = APP_USER_MODEL_IDS + identity;
        String activator = activatorFor(identity);
        List<RegistryValue> values = new ArrayList<>();
        values.add(new RegistryValue(appKey, "DisplayName", title));
        icon.ifPresent(found -> values.add(new RegistryValue(appKey, "IconUri", found.toString())));
        values.add(new RegistryValue(appKey, "CustomActivator", activator));
        values.add(new RegistryValue(CLASS_IDS + activator + LOCAL_SERVER, DEFAULT_VALUE, "\"" + launcher + "\""));
        return List.copyOf(values);
    }

    public List<String> keysToRemove() {
        return List.of(APP_USER_MODEL_IDS + identity, CLASS_IDS + activatorFor(identity));
    }

    public static boolean isRegistrySystem() {
        return WindowsRegistry.isWindows();
    }

    public boolean register() {
        return WindowsRegistry.isWindows() && values().stream().allMatch(WindowsRegistry::write);
    }

    public boolean uninstall() {
        return WindowsRegistry.isWindows() && keysToRemove().stream().allMatch(WindowsRegistry::deleteTree);
    }
}
