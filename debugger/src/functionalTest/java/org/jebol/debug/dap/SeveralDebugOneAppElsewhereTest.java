package org.jebol.debug.dap;

import org.jebol.debug.Debugger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SeveralDebugOneAppElsewhereTest extends SeveralDebugOneApp {

    private final Debugger breakpointsHere = new Debugger(files);
    private final RunElsewhere elsewhere = new RunElsewhere(breakpointsHere);
    private Optional<APage> page = Optional.empty();

    private final class AppElsewhere implements ConnectedEditors.RunningApp {

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            return elsewhere.describeRun(follower, List.of());
        }

        @Override
        public void startAgain() {
        }

        @Override
        public void end() {
            askedOfApp.add("end");
        }
    }

    @Override
    ConnectedEditors listenForEditors() {
        return new ConnectedEditors(breakpointsHere, files, elsewhere, new AppElsewhere(), askedOfApp::add);
    }

    @Override
    void startApp() {
        page = Optional.of(new APage(elsewhere, files, OneFile.PATH).open());
    }

    @Override
    void closeApp() {
        page.ifPresent(APage::close);
    }

    @Test
    @DisplayName("a page that opens next has the breakpoints of both")
    void theNextPageHasBoth() {
        model().setBreakpoints(OneFile.PATH, 2);
        model().ask("configurationDone");
        window().setBreakpoints(OneFile.PATH, 3);
        window().ask("configurationDone");
        startApp();
        assertThat(model().awaitStop()).isEqualTo("breakpoint main.reb:2");
        page.orElseThrow().vanish();
        startApp();

        model().awaitWentOn();
        assertThat(model().awaitStop()).isEqualTo("breakpoint main.reb:2");
        model().ask("continue");
        assertThat(model().awaitStop()).isEqualTo("breakpoint main.reb:3");
    }

    @Test
    @DisplayName("what a page prints goes to both")
    void bothReadWhatIsPrinted() {
        for (AnEditor each : List.of(window(), model())) {
            each.checkFiles();
            each.ask("configurationDone");
        }
        startApp();

        for (AnEditor each : List.of(window(), model())) {
            each.awaitRunBegan();
            assertThat(each.awaitPrinted("3")).startsWith("3");
        }
    }

    @Test
    @DisplayName("a page that has lost its line to the computer goes on, past the breakpoints of both")
    void goesOnWithoutTheComputer() throws Exception {
        model().setBreakpoints(OneFile.PATH, 2);
        model().ask("configurationDone");
        window().setBreakpoints(OneFile.PATH, 2, 3);
        window().ask("configurationDone");
        startApp();
        model().awaitStop();
        window().awaitStop();

        page.orElseThrow().loseLine();

        assertThat(page.orElseThrow().nextPrinted()).isEqualTo("3");
    }
}
