package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.AppIcon;
import dev.jebol.adapter.host.DesktopScreen;
import dev.jebol.adapter.host.DesktopWindows;
import dev.jebol.adapter.host.MacWindowServer;
import dev.jebol.adapter.host.WindowsAppIdentity;
import dev.jebol.adapter.host.WindowsDesktop;
import dev.jebol.adapter.web.ServedPage;
import dev.jebol.domain.host.HostPorts;

import java.awt.AWTError;
import java.awt.GraphicsEnvironment;
import java.io.PrintStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

final class ChosenScreen {

    private static final String SWITCH = "--screen=";
    private static final String WINDOW = "window";
    private static final String PAGE = "web";

    private static final String HEADLESS_PROPERTY = "java.awt.headless";

    private static final String X_DISPLAY = "DISPLAY";

    private static final String WAYLAND_DISPLAY = "WAYLAND_DISPLAY";

    private static final String PAGE_CLASS = "/dev/jebol/adapter/web/ServedPage.class";

    private final String[] arguments;

    ChosenScreen(String[] arguments) {
        this.arguments = arguments.clone();
    }

    void chooseHeadlessMode() {
        chooseHeadlessMode(System.getProperty("os.name", ""), System.getenv(), MacWindowServer::isReachable,
                WindowsDesktop::isReachable);
    }

    void chooseHeadlessMode(String operatingSystem, Map<String, String> environment,
                            BooleanSupplier macWindowServer, BooleanSupplier windowsDesktop) {
        boolean canShowWindow = isWindow()
                && canReachDisplay(operatingSystem, environment, macWindowServer, windowsDesktop);
        System.setProperty(HEADLESS_PROPERTY, Boolean.toString(!canShowWindow));
    }

    private static boolean canReachDisplay(String operatingSystem, Map<String, String> environment,
                                           BooleanSupplier macWindowServer, BooleanSupplier windowsDesktop) {
        String named = operatingSystem.toLowerCase(Locale.ROOT);
        if (named.startsWith("windows")) {
            return windowsDesktop.getAsBoolean();
        }
        if (named.startsWith("mac")) {
            return macWindowServer.getAsBoolean();
        }
        return !environment.getOrDefault(X_DISPLAY, "").isBlank()
                || !environment.getOrDefault(WAYLAND_DISPLAY, "").isBlank();
    }

    boolean isAskedFor() {
        return switchValue().isPresent();
    }

    String[] withoutSwitch() {
        return Arrays.stream(arguments)
                .filter(each -> !each.startsWith(SWITCH))
                .toArray(String[]::new);
    }

    HostPorts attachTo(HostPorts ports, PrintStream out, boolean forScript) {
        String asked = switchValue().orElseThrow();
        return switch (asked.toLowerCase(Locale.ROOT)) {
            case WINDOW -> PackagedApp.readFrom(arguments)
                    .map(app -> attachWindowsOfApp(app, ports))
                    .orElseGet(() -> attachWindows(windowScreen(out, ports), ports));
            case PAGE -> attachPage(ports, out, forScript);
            default -> throw refuseUnknownScreen();
        };
    }

    KeptScreen keepBetweenRuns(PrintStream out) {
        return switch (switchValue().map(asked -> asked.toLowerCase(Locale.ROOT)).orElse("")) {
            case "" -> new KeptScreen.NoScreen();
            case WINDOW -> keepWindows();
            case PAGE -> new KeptScreen.Page(out);
            default -> throw refuseUnknownScreen();
        };
    }

    private static KeptScreen keepWindows() {
        refuseUnreachableDisplay();
        return new KeptScreen.Windows();
    }

    private static void refuseUnreachableDisplay() {
        findWhyDisplayIsUnreachable().ifPresent(unreachable -> {
            throw new IllegalArgumentException("no window can be shown: " + unreachable.getMessage(), unreachable);
        });
    }

    private IllegalArgumentException refuseUnknownScreen() {
        return new IllegalArgumentException(
                "there is no screen called " + switchValue().orElseThrow() + "; it is " + WINDOW + " or " + PAGE);
    }

    private boolean isWindow() {
        return switchValue().filter(WINDOW::equalsIgnoreCase).isPresent();
    }

    private static Optional<AWTError> findWhyDisplayIsUnreachable() {
        try {
            GraphicsEnvironment.getLocalGraphicsEnvironment();
            return Optional.empty();
        } catch (AWTError unreachable) {
            return Optional.of(unreachable);
        }
    }

    private static HostPorts attachWindows(DesktopScreen screen, HostPorts ports) {
        return ports.withScreen(screen).withWindows(DesktopWindows.onThisMachine());
    }

    private static HostPorts attachWindowsOfApp(PackagedApp app, HostPorts ports) {
        if (findWhyDisplayIsUnreachable().isPresent()) {
            return ports;
        }
        DesktopScreen screen = DesktopScreen.onThisMachine(ports.carriedFiles());
        dressAsTheApp(screen, app);
        return attachWindows(screen, ports);
    }

    private static DesktopScreen windowScreen(PrintStream out, HostPorts ports) {
        refuseUnreachableDisplay();
        DesktopScreen screen = DesktopScreen.onThisMachine(ports.carriedFiles());
        out.println(screen.hasDisplay()
                ? "Screen: a native window."
                : "Screen: asked for a window and this machine has no display.");
        return screen;
    }

    private static void dressAsTheApp(DesktopScreen screen, PackagedApp app) {
        WindowsAppIdentity.declareForProcess(app.identity());
        screen.belongingTo(app.identity());
        app.icon().filter(Files::isRegularFile).map(AppIcon::readFrom).ifPresent(screen::wearing);
    }

    private static HostPorts attachPage(HostPorts ports, PrintStream out, boolean forScript) {
        if (ChosenScreen.class.getResource(PAGE_CLASS) == null) {
            throw new IllegalArgumentException("jebol-core has no page to show a screen on: use jebol-full");
        }
        return ServedPage.attachTo(ports, out, forScript);
    }

    private Optional<String> switchValue() {
        for (String each : arguments) {
            if (each.startsWith(SWITCH)) {
                return Optional.of(each.substring(SWITCH.length()));
            }
        }
        return Optional.empty();
    }
}
