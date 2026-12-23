package org.jebol.dev;

import java.io.IOException;
import java.io.PrintStream;
import java.net.BindException;

public final class DevTools {

    private static final int MISUSED = 2;

    private DevTools() {
    }

    public static void main(String[] arguments) {
        try {
            serve(DevCommand.readFrom(arguments), System.out);
        } catch (IllegalArgumentException | IOException refused) {
            System.err.println(refused.getMessage());
            System.exit(MISUSED);
        }
    }

    private static void serve(DevCommand command, PrintStream out) throws IOException {
        DevServer server;
        try {
            server = DevServer.serve(command.folder(), command.port(), name -> out.println("changed: " + name));
        } catch (BindException taken) {
            throw new IllegalArgumentException("port " + command.port() + " is taken", taken);
        }
        out.println("Serving " + command.folder() + " to this machine only.");
        out.println(server.addressOf(command.entry()));
    }
}
