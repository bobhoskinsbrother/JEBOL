package dev.jebol.dev;

import dev.jebol.adapter.cli.AppEntry;
import dev.jebol.adapter.cli.JebolCommandLine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

record DevCommand(Path app, int port, boolean servesAlone, Optional<Path> site, Optional<Path> androidPackage,
                  Optional<Path> simulatorApp, Optional<String> device, Optional<Integer> debugPort,
                  Optional<Path> note, boolean runsWithEditor, JebolCommandLine forJebol) {

    static final String STARTED_BY_EDITOR = "--debug";
    static final String CONFINED = "--confined";
    static final String DEBUG_PORT_SWITCH = "--debug-port";
    static final String WITH_EDITOR_SWITCH = "--with-editor";
    static final String PORT_SWITCH = "--port";
    static final String SERVE_SWITCH = "--serve";
    static final String SITE_SWITCH = "--site";
    static final String ANDROID_SWITCH = "--android";
    static final String IOS_SWITCH = "--ios";
    static final String DEVICE_SWITCH = "--device";
    static final String NOTE_SWITCH = "--note";
    private static final String WORKBENCH = "jebol.devtools.announce";
    static final String USAGE = """
            usage: java -jar jebol-dev.jar [--port number] [--serve] [jebol's switches] script-or-folder [arguments]
                   java -jar jebol-dev.jar --debug-port number [--with-editor] [jebol's switches] script-or-folder [arguments]
                   java -jar jebol-dev.jar [--port number] [--debug-port number] --site site-folder app-folder
                   java -jar jebol-dev.jar [--port number] [--debug-port number] --android app.apk [--device serial] app-folder
                   java -jar jebol-dev.jar [--port number] [--debug-port number] --ios app.app [--device name] app-folder
                   java -jar jebol-dev.jar --debug
              --port number        serve on this port, where any free one is used
              --serve              only serve, and run nothing here
              --debug-port number  let an editor on this machine debug the app through this port, 0 for any free one
              --note file          write the debug port and where the app runs in this file while the app is open
              --with-editor        run the app for the editor that connects: it starts then, prints there, and ends with it
              --debug              what an editor starts to debug an app it names itself
              --screen=window|web  one of jebol's: show the app in a window, or on a page in a browser
              --site site-folder   run the app in the browser itself, on the site the build tools made for it
              --android app.apk    run the app on an Android phone, from the debug package the build tools made for it
              --ios app.app        run the app in the iOS simulator, from the app the build tools made for it
              --device name        the phone or simulator to run it on, where there is more than one""";

    private static final Set<String> PLACES_ELSEWHERE = Set.of(SITE_SWITCH, ANDROID_SWITCH, IOS_SWITCH);
    private static final Set<String> PLACES_WITH_DEVICES = Set.of(ANDROID_SWITCH, IOS_SWITCH);
    private static final Set<String> SWITCHES_ALONE = Set.of(SERVE_SWITCH, WITH_EDITOR_SWITCH);
    private static final Set<String> SWITCHES_WITH_VALUE =
            Set.of(PORT_SWITCH, SITE_SWITCH, ANDROID_SWITCH, IOS_SWITCH, DEVICE_SWITCH, DEBUG_PORT_SWITCH,
                    NOTE_SWITCH);
    private static final String INFORMATION = "Info.plist";
    private static final int ANY_FREE_PORT = 0;
    private static final int SMALLEST_PORT = 1;
    private static final int LARGEST_PORT = 65535;

    static DevCommand readFrom(List<String> arguments) {
        Map<String, String> given = new HashMap<>();
        Set<String> alone = new HashSet<>();
        int at = 0;
        while (at < arguments.size()) {
            if (SWITCHES_ALONE.contains(arguments.get(at))) {
                alone.add(arguments.get(at));
                at++;
            } else if (SWITCHES_WITH_VALUE.contains(arguments.get(at)) && at + 1 < arguments.size()) {
                given.put(arguments.get(at), arguments.get(at + 1));
                at += 2;
            } else {
                break;
            }
        }
        JebolCommandLine forJebol = new JebolCommandLine(arguments.subList(at, arguments.size()));
        boolean servesAlone = alone.contains(SERVE_SWITCH);
        boolean runsWithEditor = alone.contains(WITH_EDITOR_SWITCH);
        if (!forJebol.runsAnApp() || isContradictory(given.keySet(), servesAlone, forJebol)
                || (runsWithEditor && !isDebuggedHere(given.keySet()))
                || (given.containsKey(NOTE_SWITCH) && !given.containsKey(DEBUG_PORT_SWITCH))) {
            throw new IllegalArgumentException(USAGE);
        }
        DevCommand command = new DevCommand(Path.of(forJebol.script().orElseThrow()).toAbsolutePath().normalize(),
                Optional.ofNullable(given.get(PORT_SWITCH)).map(written -> readPort(written, SMALLEST_PORT))
                        .orElse(ANY_FREE_PORT),
                servesAlone,
                Optional.ofNullable(given.get(SITE_SWITCH)).map(DevCommand::readSite),
                Optional.ofNullable(given.get(ANDROID_SWITCH)).map(DevCommand::readPackage),
                Optional.ofNullable(given.get(IOS_SWITCH)).map(DevCommand::readSimulatorApp),
                Optional.ofNullable(given.get(DEVICE_SWITCH)),
                Optional.ofNullable(given.get(DEBUG_PORT_SWITCH)).map(written -> readPort(written, ANY_FREE_PORT)),
                Optional.ofNullable(given.get(NOTE_SWITCH)).map(written -> Path.of(written).toAbsolutePath().normalize()),
                runsWithEditor, forJebol);
        command.findEntry();
        if (runsElsewhere(given.keySet()) && command.appFolder().isEmpty()) {
            throw new IllegalArgumentException(command.app() + " is not an app's folder, and "
                    + (command.site().isPresent() ? "a site" : "a package") + " is made of one");
        }
        return command;
    }

    boolean runsHere() {
        return !servesAlone && site.isEmpty() && androidPackage.isEmpty() && simulatorApp.isEmpty();
    }

    void announceDebugger(int openPort, String address) throws IOException {
        note.ifPresent(file -> NoteOfOpenApp.about(file, openPort, namePlace(), address).leave());
        String tools = System.getProperty(WORKBENCH);
        if (tools == null) {
            return;
        }
        String executable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String place = runsHere() ? "window" : namePlace();
        Process announced = new ProcessBuilder(executable, "-jar", tools, "register-run", folder().toString(),
                Integer.toString(openPort), Long.toString(ProcessHandle.current().pid()),
                place, address).redirectErrorStream(true).start();
        try {
            if (!announced.waitFor(45, TimeUnit.SECONDS)) {
                throw new IOException("the dev tools' service did not register the app");
            }
            if (announced.exitValue() != 0) {
                throw new IOException(new String(announced.getInputStream().readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8).strip());
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while registering the app", stopped);
        } finally {
            announced.destroy();
        }
    }

    private String namePlace() {
        if (site.isPresent()) {
            return "page";
        }
        if (androidPackage.isPresent()) {
            return "android";
        }
        return simulatorApp.isPresent() ? "ios" : "here";
    }

    Path folder() {
        return appFolder().orElseGet(app::getParent);
    }

    List<String> namesOfFolder() throws IOException {
        return Stream.of(folder(), folder().toRealPath()).map(Path::toString).distinct().toList();
    }

    Optional<Path> appFolder() {
        return Files.isDirectory(app) ? Optional.of(app) : Optional.empty();
    }

    String findEntry() {
        if (appFolder().isEmpty() && !Files.isRegularFile(app)) {
            throw new IllegalArgumentException("there is no " + app + " to run");
        }
        Path entry = appFolder().map(AppEntry::find).orElse(app);
        return folder().relativize(entry).toString().replace('\\', '/');
    }

    private static boolean isContradictory(Set<String> given, boolean servesAlone, JebolCommandLine forJebol) {
        return (runsElsewhere(given) && (servesAlone || forJebol.written().size() > 1))
                || given.stream().filter(PLACES_ELSEWHERE::contains).count() > 1
                || (given.contains(DEBUG_PORT_SWITCH) && servesAlone)
                || (given.contains(DEVICE_SWITCH) && Collections.disjoint(given, PLACES_WITH_DEVICES));
    }

    private static boolean isDebuggedHere(Set<String> given) {
        return given.contains(DEBUG_PORT_SWITCH) && !runsElsewhere(given);
    }

    private static boolean runsElsewhere(Set<String> given) {
        return !Collections.disjoint(given, PLACES_ELSEWHERE);
    }

    private static Path readSite(String written) {
        Path site = Path.of(written).toAbsolutePath().normalize();
        if (!DevSite.isSite(site)) {
            throw new IllegalArgumentException(
                    site + " is not a site the build tools made: it has no index.html with an app.json beside it");
        }
        return site;
    }

    private static Path readPackage(String written) {
        Path made = Path.of(written).toAbsolutePath().normalize();
        if (!Files.isRegularFile(made)) {
            throw new IllegalArgumentException("there is no " + made + ": the build tools make it when they package the app for Android");
        }
        return made;
    }

    private static Path readSimulatorApp(String written) {
        Path made = Path.of(written).toAbsolutePath().normalize();
        if (!Files.isRegularFile(made.resolve(INFORMATION))) {
            throw new IllegalArgumentException(made + " is not an app for the simulator: the build tools make one when they package the app for iOS");
        }
        return made;
    }

    private static int readPort(String written, int smallest) {
        try {
            int port = Integer.parseInt(written);
            if (port >= smallest && port <= LARGEST_PORT) {
                return port;
            }
        } catch (NumberFormatException notANumber) {
            throw new IllegalArgumentException(written + " is not a port", notANumber);
        }
        throw new IllegalArgumentException(written + " is not a port");
    }
}
