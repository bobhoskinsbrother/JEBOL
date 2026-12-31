package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.adapter.host.WindowsAppRegistration;
import dev.jebol.application.LayeredFiles;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

record PackagedApp(String identity, Path carried, Optional<Path> icon, boolean isUninstalling,
                   boolean hasMachineFiles, boolean isTyped) {

    static final String PACKAGED_SWITCH = "--packaged";
    static final String CARRIED_SWITCH = "--carried";
    static final String ICON_SWITCH = "--icon";
    static final String UNINSTALL_SWITCH = "--uninstall";
    static final String FIRED_SWITCH = "--fired";
    static final String LAUNCHER_PROPERTY = "jpackage.app-path";
    static final String IDENTITY_PROPERTY = "jebol.packaged";
    static final String CARRIED_PROPERTY = "jebol.carried";
    static final String ICON_PROPERTY = "jebol.icon";
    static final String ENTRY_PROPERTY = "jebol.entry";
    static final String SERVICE_PROPERTY = "jebol.service";
    static final String COLOUR_PROPERTY = "jebol.colour";
    static final String LOOK_PROPERTY = "jebol.look";
    static final String COLOUR_SWITCH = "--app-colour";
    static final String LOOK_SWITCH = "--app-look";
    static final String FILES_PROPERTY = "jebol.files";
    static final String FILES_SWITCH = "--app-files";
    static final String STARTED_PROPERTY = "jebol.started";
    static final String STARTED_SWITCH = "--app-started";
    static final String NOTIFIES_PROPERTY = "jebol.notifies";
    private static final String MACHINE_FILES = "machine";
    private static final String TYPED = "typed";
    private static final String WINDOW_SWITCH = "--screen=window";
    private static final String WINDOWS_LAUNCHER_SUFFIX = ".exe";
    private static final String STARTED_BY_COM = "-Embedding";

    static String[] argumentsFrom(Map<?, ?> launcherProperties, String[] typed) {
        Object identity = launcherProperties.get(IDENTITY_PROPERTY);
        if (identity == null) {
            return typed;
        }
        List<String> started = new ArrayList<>(List.of(PACKAGED_SWITCH, identity.toString(),
                CARRIED_SWITCH, String.valueOf(launcherProperties.get(CARRIED_PROPERTY))));
        Optional.ofNullable(launcherProperties.get(ICON_PROPERTY))
                .ifPresent(icon -> started.addAll(List.of(ICON_SWITCH, icon.toString())));
        Optional.ofNullable(launcherProperties.get(COLOUR_PROPERTY))
                .ifPresent(colour -> started.addAll(List.of(COLOUR_SWITCH, colour.toString())));
        Optional.ofNullable(launcherProperties.get(LOOK_PROPERTY))
                .ifPresent(look -> started.addAll(List.of(LOOK_SWITCH, look.toString())));
        if (MACHINE_FILES.equals(launcherProperties.get(FILES_PROPERTY))) {
            started.addAll(List.of(FILES_SWITCH, MACHINE_FILES));
        }
        if (TYPED.equals(launcherProperties.get(STARTED_PROPERTY))) {
            started.addAll(List.of(STARTED_SWITCH, TYPED));
        }
        if (!isService(launcherProperties)) {
            started.add(WINDOW_SWITCH);
        }
        started.add(String.valueOf(launcherProperties.get(ENTRY_PROPERTY)));
        Arrays.stream(typed).filter(argument -> !argument.equals(STARTED_BY_COM)).forEach(started::add);
        return started.toArray(String[]::new);
    }

    static Optional<String> windowsServiceName(Map<?, ?> launcherProperties, String systemName) {
        if (!isService(launcherProperties) || !systemName.toLowerCase(Locale.ROOT).startsWith("windows")) {
            return Optional.empty();
        }
        return Optional.ofNullable(launcherProperties.get(IDENTITY_PROPERTY)).map(Object::toString);
    }

    static boolean isService(Map<?, ?> launcherProperties) {
        return Boolean.parseBoolean(String.valueOf(launcherProperties.get(SERVICE_PROPERTY)));
    }

    static Optional<Fired> firedFrom(String[] arguments) {
        for (int at = 0; at + 2 < arguments.length; at++) {
            if (arguments[at].equals(FIRED_SWITCH)) {
                try {
                    return Optional.of(new Fired(Firing.Kind.valueOf(arguments[at + 1].toUpperCase(Locale.ROOT)),
                            arguments[at + 2]));
                } catch (IllegalArgumentException unknownKind) {
                    return Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    static Optional<PackagedApp> readFrom(String[] arguments) {
        Optional<String> identity = trailingArgument(PACKAGED_SWITCH, arguments);
        Optional<String> carried = trailingArgument(CARRIED_SWITCH, arguments);
        if (identity.isEmpty() && carried.isEmpty()) {
            return Optional.empty();
        }
        if (identity.isEmpty() || carried.isEmpty()) {
            throw new IllegalArgumentException("a packaged app is started with both " + PACKAGED_SWITCH
                    + " <identity> and " + CARRIED_SWITCH + " <folder>");
        }
        return Optional.of(new PackagedApp(identity.get(), Path.of(carried.get()).toAbsolutePath().normalize(),
                trailingArgument(ICON_SWITCH, arguments).map(Path::of), List.of(arguments).contains(UNINSTALL_SWITCH),
                trailingArgument(FILES_SWITCH, arguments).filter(MACHINE_FILES::equals).isPresent(),
                trailingArgument(STARTED_SWITCH, arguments).filter(TYPED::equals).isPresent()));
    }

    String chooseStartingFolder(String startedIn) {
        return hasMachineFiles && !isTyped ? carried.toString() : startedIn;
    }

    boolean isToRegister(Map<?, ?> launcherProperties) {
        return !isTyped || Boolean.parseBoolean(String.valueOf(launcherProperties.get(NOTIFIES_PROPERTY)));
    }

    Optional<WindowsAppRegistration> windowsRegistration() {
        return Optional.ofNullable(System.getProperty(LAUNCHER_PROPERTY))
                .map(Path::of)
                .map(launcher -> WindowsAppRegistration.of(identity, titleOf(launcher), launcher, icon));
    }

    private static String titleOf(Path launcher) {
        String name = launcher.getFileName().toString();
        return name.toLowerCase(Locale.ROOT).endsWith(WINDOWS_LAUNCHER_SUFFIX)
                ? name.substring(0, name.length() - WINDOWS_LAUNCHER_SUFFIX.length())
                : name;
    }

    private static Optional<String> trailingArgument(String switchName, String[] arguments) {
        for (int at = 0; at + 1 < arguments.length; at++) {
            if (arguments[at].equals(switchName)) {
                return Optional.of(arguments[at + 1]);
            }
        }
        return Optional.empty();
    }

    static boolean isOwnSwitch(String argument) {
        return argument.equals(PACKAGED_SWITCH) || argument.equals(CARRIED_SWITCH) || argument.equals(ICON_SWITCH)
                || argument.equals(COLOUR_SWITCH) || argument.equals(LOOK_SWITCH) || argument.equals(FILES_SWITCH)
                || argument.equals(STARTED_SWITCH);
    }

    static DeclaredApp declaredAppFrom(String[] arguments) {
        return DeclaredApp.fromWritten(trailingArgument(COLOUR_SWITCH, arguments).orElse(null),
                trailingArgument(LOOK_SWITCH, arguments).orElse(null));
    }

    Path store() {
        Path store = storeFolder(identity, System.getProperty("os.name", ""), System.getenv(),
                System.getProperty("user.home", "."));
        try {
            return Files.createDirectories(store);
        } catch (IOException unmade) {
            throw new UncheckedIOException(unmade);
        }
    }

    static Path storeFolder(String identity, String systemName, Map<String, String> environment, String userHome) {
        String system = systemName.toLowerCase(Locale.ROOT);
        String home = Optional.ofNullable(environment.get("HOME")).filter(value -> !value.isEmpty()).orElse(userHome);
        if (system.startsWith("windows")) {
            return Path.of(Optional.ofNullable(environment.get("APPDATA")).orElse(home + "/AppData/Roaming"), identity);
        }
        if (system.startsWith("mac")) {
            return Path.of(home, "Library", "Application Support", identity);
        }
        return Optional.ofNullable(environment.get("XDG_DATA_HOME"))
                .filter(PackagedApp::isAbsoluteXdgPath)
                .map(value -> Path.of(value, identity))
                .orElseGet(() -> Path.of(home, ".local", "share", identity));
    }

    private static boolean isAbsoluteXdgPath(String value) {
        return value.startsWith("/");
    }

    String findCarriedScript(String script) {
        Path named = Path.of(script);
        return (named.isAbsolute() ? named : carried.resolve(named)).normalize().toString();
    }

    LayeredFiles filesOver(FileSystemPort store) {
        return new LayeredFiles(store, FileSystemPort.rootFileSystem(carried));
    }
}
