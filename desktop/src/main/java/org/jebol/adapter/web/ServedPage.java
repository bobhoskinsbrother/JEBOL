package org.jebol.adapter.web;

import org.jebol.application.OneSurfaceScreen;
import org.jebol.domain.host.HostPorts;

import java.io.IOException;
import java.io.PrintStream;

public final class ServedPage {

    private static final int ANY_AVAILABLE_PORT = 0;

    private static final long BROWSER_POLLING_WAIT_MILLISECONDS = 50;

    private static final String PICK_FOLDER = "picked/";

    private ServedPage() {
    }

    public static HostPorts attachTo(HostPorts ports, PrintStream out, boolean forScript) {
        try {
            WebScreenServer serving = WebScreenServer.on(ANY_AVAILABLE_PORT, ports.carriedFiles());
            OneSurfaceScreen screen = PageScreen.showTo(serving, ports.carriedFiles());
            serving.reportTo(screen);
            PickedFiles picked = new PickedFiles(ports.files(), PICK_FOLDER, serving);
            if (forScript) {
                out.println("Screen: a page at " + serving.address()
                        + " -- the script starts once it is open.");
                waitForBrowser(screen);
            } else {
                out.println("Screen: a page at " + serving.address() + " -- open it, then VIEW.");
            }
            return ports.withScreen(screen)
                    .withFiles(picked)
                    .withWindows(new PageWindows(serving, picked));
        } catch (IOException couldNotListen) {
            throw new IllegalStateException(
                    "the page could not be served: " + couldNotListen.getMessage(), couldNotListen);
        }
    }

    private static void waitForBrowser(OneSurfaceScreen screen) {
        while (!screen.hasDisplay()) {
            try {
                Thread.sleep(BROWSER_POLLING_WAIT_MILLISECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
