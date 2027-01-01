package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.DesktopScreen;
import dev.jebol.adapter.host.DesktopWindows;
import dev.jebol.adapter.host.StandingWindows;
import dev.jebol.adapter.web.ServedPage;
import dev.jebol.domain.host.HostPorts;

import java.io.PrintStream;
import java.util.Optional;
import java.util.function.BooleanSupplier;

abstract class KeptScreen implements AutoCloseable {

    abstract HostPorts attachTo(HostPorts ports, BooleanSupplier givenUp);

    Optional<String> findPageAwaitingBrowser() {
        return Optional.empty();
    }

    boolean hasShownWindow() {
        return false;
    }

    void stopAsking() {
    }

    void endRun(boolean keepsWindows) {
    }

    void whenOperatorClosesLast(Runnable stop) {
    }

    @Override
    public void close() {
    }

    static final class NoScreen extends KeptScreen {

        @Override
        HostPorts attachTo(HostPorts ports, BooleanSupplier givenUp) {
            return ports;
        }
    }

    static final class Windows extends KeptScreen {

        private DesktopScreen screen;
        private StandingWindows standing = StandingWindows.none();
        private Runnable stop = () -> {
        };

        @Override
        HostPorts attachTo(HostPorts ports, BooleanSupplier givenUp) {
            screen = DesktopScreen.onThisMachine(ports.carriedFiles()).showingIn(standing);
            return ports.withScreen(screen).withWindows(DesktopWindows.onThisMachine());
        }

        @Override
        boolean hasShownWindow() {
            return screen.hasOpenedWindow();
        }

        @Override
        void stopAsking() {
            DesktopWindows.dismissDialogs();
        }

        @Override
        void endRun(boolean keepsWindows) {
            standing = screen.leaveWindows();
            standing.whenOperatorClosesLast(stop);
            if (!keepsWindows) {
                standing.closeAll();
            }
        }

        @Override
        void whenOperatorClosesLast(Runnable stopped) {
            stop = stopped;
        }

        @Override
        public void close() {
            standing.closeAll();
        }
    }

    static final class Page extends KeptScreen {

        private final PrintStream out;
        private volatile ServedPage page;

        Page(PrintStream out) {
            this.out = out;
        }

        @Override
        HostPorts attachTo(HostPorts ports, BooleanSupplier givenUp) {
            if (page == null) {
                page = ServedPage.serve(ports.carriedFiles());
                page.announceTo(out);
            }
            HostPorts attached = page.showScreenOf(ports);
            page.waitForBrowser(out, givenUp);
            return attached;
        }

        @Override
        Optional<String> findPageAwaitingBrowser() {
            return Optional.ofNullable(page).flatMap(ServedPage::findAddressAwaitingBrowser);
        }

        @Override
        boolean hasShownWindow() {
            return page.hasShownWindow();
        }

        @Override
        void stopAsking() {
            if (page != null) {
                page.stopAsking();
            }
        }

        @Override
        public void close() {
            if (page != null) {
                page.close();
            }
        }
    }
}
