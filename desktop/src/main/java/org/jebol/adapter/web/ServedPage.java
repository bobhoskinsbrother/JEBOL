package org.jebol.adapter.web;

import org.jebol.application.OneSurfaceScreen;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.host.HostPorts;

import java.io.IOException;
import java.io.PrintStream;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public final class ServedPage implements AutoCloseable {

    private static final int ANY_AVAILABLE_PORT = 0;

    private static final long BROWSER_POLLING_WAIT_MILLISECONDS = 50;

    private static final String PICK_FOLDER = "picked/";

    private final WebScreenServer serving;
    private Optional<OneSurfaceScreen> screen = Optional.empty();

    private ServedPage(WebScreenServer serving) {
        this.serving = serving;
    }

    public static HostPorts attachTo(HostPorts ports, PrintStream out, boolean forScript) {
        ServedPage page = serve(ports.carriedFiles());
        HostPorts attached = page.showScreenOf(ports);
        if (forScript) {
            page.announceTo(out);
            page.waitForBrowser(() -> false);
        } else {
            out.println("Screen: a page at " + page.serving.address() + " -- open it, then VIEW.");
        }
        return attached;
    }

    public static ServedPage serve(FilePort carriedFiles) {
        try {
            return new ServedPage(WebScreenServer.on(ANY_AVAILABLE_PORT, carriedFiles));
        } catch (IOException couldNotListen) {
            throw new IllegalStateException(
                    "the page could not be served: " + couldNotListen.getMessage(), couldNotListen);
        }
    }

    public void announceTo(PrintStream out) {
        out.println("Screen: a page at " + serving.address() + " -- the script starts once it is open.");
    }

    public HostPorts showScreenOf(HostPorts ports) {
        OneSurfaceScreen next = PageScreen.showTo(serving, ports.carriedFiles());
        screen = Optional.of(next);
        serving.reportTo(next);
        PickedFiles picked = new PickedFiles(ports.files(), PICK_FOLDER, serving);
        return ports.withScreen(next)
                .withFiles(picked)
                .withWindows(new PageWindows(serving, picked));
    }

    public void waitForBrowser(BooleanSupplier givenUp) {
        while (!serving.isConnected() && !givenUp.getAsBoolean()) {
            try {
                Thread.sleep(BROWSER_POLLING_WAIT_MILLISECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public boolean hasShownWindow() {
        return screen.filter(OneSurfaceScreen::hasOpenedWindow).isPresent();
    }

    public void stopAsking() {
        serving.stopAsking();
    }

    @Override
    public void close() {
        serving.close();
    }
}
