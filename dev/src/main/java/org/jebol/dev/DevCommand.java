package org.jebol.dev;

import org.jebol.adapter.cli.AppEntry;
import org.jebol.adapter.cli.JebolCommandLine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

record DevCommand(Path app, int port, boolean servesAlone, Optional<Path> site, JebolCommandLine forJebol) {

    static final String PORT_SWITCH = "--port";
    static final String SERVE_SWITCH = "--serve";
    static final String SITE_SWITCH = "--site";
    static final String USAGE = """
            usage: java -jar jebol-dev.jar [--port number] [--serve] [jebol's switches] script-or-folder [arguments]
                   java -jar jebol-dev.jar [--port number] --site site-folder app-folder
              --port number        serve on this port, where any free one is used
              --serve              only serve, and run nothing here
              --screen=window|web  one of jebol's: show the app in a window, or on a page in a browser
              --site site-folder   run the app in the browser itself, on the page packageWeb made for it""";

    private static final int ANY_FREE_PORT = 0;
    private static final int LARGEST_PORT = 65535;

    static DevCommand readFrom(List<String> arguments) {
        int port = ANY_FREE_PORT;
        boolean servesAlone = false;
        Optional<Path> site = Optional.empty();
        int at = 0;
        while (at < arguments.size()) {
            if (arguments.get(at).equals(PORT_SWITCH) && at + 1 < arguments.size()) {
                port = readPort(arguments.get(at + 1));
                at += 2;
            } else if (arguments.get(at).equals(SITE_SWITCH) && at + 1 < arguments.size()) {
                site = Optional.of(readSite(arguments.get(at + 1)));
                at += 2;
            } else if (arguments.get(at).equals(SERVE_SWITCH)) {
                servesAlone = true;
                at++;
            } else {
                break;
            }
        }
        JebolCommandLine forJebol = new JebolCommandLine(arguments.subList(at, arguments.size()));
        if (!forJebol.runsAnApp() || (site.isPresent() && (servesAlone || forJebol.written().size() > 1))) {
            throw new IllegalArgumentException(USAGE);
        }
        DevCommand command = new DevCommand(Path.of(forJebol.script().orElseThrow()).toAbsolutePath().normalize(),
                port, servesAlone, site, forJebol);
        command.findEntry();
        if (site.isPresent() && command.appFolder().isEmpty()) {
            throw new IllegalArgumentException(command.app() + " is not an app's folder, and a site is made of one");
        }
        return command;
    }

    Path folder() {
        return appFolder().orElseGet(app::getParent);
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

    private static Path readSite(String written) {
        Path site = Path.of(written).toAbsolutePath().normalize();
        if (!DevSite.isSite(site)) {
            throw new IllegalArgumentException(
                    site + " is not a site that packageWeb made: it has no index.html with an app.json beside it");
        }
        return site;
    }

    private static int readPort(String written) {
        try {
            int port = Integer.parseInt(written);
            if (port > ANY_FREE_PORT && port <= LARGEST_PORT) {
                return port;
            }
        } catch (NumberFormatException notANumber) {
            throw new IllegalArgumentException(written + " is not a port", notANumber);
        }
        throw new IllegalArgumentException(written + " is not a port");
    }
}
