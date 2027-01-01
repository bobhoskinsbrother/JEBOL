package dev.jebol.adapter.web;

import dev.jebol.application.OneSurfaceScreen;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.HostPorts;

import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.UnknownHostException;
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
            page.waitForBrowser(out, () -> false);
        } else {
            page.announceTo(out, " -- open it, then VIEW.");
        }
        return attached;
    }

    public static ServedPage serve(FilePort carriedFiles) {
        int port = Integer.getInteger("jebol.screen.port", ANY_AVAILABLE_PORT);
        try {
            return new ServedPage(WebScreenServer.on(port, carriedFiles));
        } catch (IOException couldNotListen) {
            throw new IllegalStateException(
                    "the page could not be served: " + couldNotListen.getMessage(), couldNotListen);
        }
    }

    public void announceTo(PrintStream out) {
        announceTo(out, " -- the script starts once it is open.");
    }

    private void announceTo(PrintStream out, String hint) {
        out.println("Screen: a page at " + serving.address() + hint);
        if (Boolean.getBoolean("jebol.screen.ssh")) {
            out.println(sshForwarding(serving.port()));
        }
    }

    private static String sshForwarding(int pagePort) {
        String[] ssh = System.getenv().getOrDefault("SSH_CONNECTION", "").strip().split("\\s+");
        String machine = ssh.length == 4 ? ssh[2] : machineName();
        String sshPort = ssh.length == 4 && !ssh[3].equals("22") ? " -p " + ssh[3] : "";
        return "ssh -L " + pagePort + ":127.0.0.1:" + pagePort + sshPort
                + " " + System.getProperty("user.name") + "@" + machine;
    }

    private static String machineName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException unnamed) {
            return "this-machine";
        }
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

    public void waitForBrowser(PrintStream out, BooleanSupplier givenUp) {
        serving.waitForBrowserWith(() -> {
            announceTo(out, " -- the script waits until you open it again.");
            waitUntilConnected(givenUp);
        });
        waitUntilConnected(givenUp);
    }

    private void waitUntilConnected(BooleanSupplier givenUp) {
        while (!serving.isConnected() && !givenUp.getAsBoolean()) {
            try {
                Thread.sleep(BROWSER_POLLING_WAIT_MILLISECONDS);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public Optional<String> findAddressAwaitingBrowser() {
        return serving.isConnected() ? Optional.empty() : Optional.of(serving.address());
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
