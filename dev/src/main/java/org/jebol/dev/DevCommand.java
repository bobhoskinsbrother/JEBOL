package org.jebol.dev;

import org.jebol.adapter.cli.AppEntry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

record DevCommand(Path folder, String entry, int port) {

    static final String PORT_SWITCH = "--port";
    static final String USAGE = "usage: java -jar jebol-dev.jar [--port number] script-or-folder";

    private static final int ANY_FREE_PORT = 0;
    private static final int LARGEST_PORT = 65535;

    static DevCommand readFrom(String[] arguments) {
        List<String> named = new ArrayList<>();
        int port = ANY_FREE_PORT;
        for (int at = 0; at < arguments.length; at++) {
            if (arguments[at].equals(PORT_SWITCH) && at + 1 < arguments.length) {
                port = readPort(arguments[++at]);
            } else if (arguments[at].startsWith("-")) {
                throw new IllegalArgumentException(USAGE);
            } else {
                named.add(arguments[at]);
            }
        }
        if (named.size() != 1) {
            throw new IllegalArgumentException(USAGE);
        }
        Path entry = findEntry(Path.of(named.getFirst()));
        Path folder = Files.isDirectory(Path.of(named.getFirst()))
                ? Path.of(named.getFirst()).toAbsolutePath().normalize()
                : entry.getParent();
        return new DevCommand(folder, folder.relativize(entry).toString().replace('\\', '/'), port);
    }

    private static Path findEntry(Path given) {
        if (Files.isDirectory(given)) {
            return AppEntry.find(given);
        }
        if (!Files.isRegularFile(given)) {
            throw new IllegalArgumentException("there is no " + given + " to serve");
        }
        return given.toAbsolutePath().normalize();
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
