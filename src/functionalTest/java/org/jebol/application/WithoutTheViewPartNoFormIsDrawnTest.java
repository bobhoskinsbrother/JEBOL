package org.jebol.application;

import org.jebol.domain.host.ConsolePort;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.ScreenEvent;
import org.jebol.domain.host.ScreenMetric;
import org.jebol.domain.host.ScreenPort;
import org.jebol.domain.host.WindowPort;
import org.jebol.domain.render.TextMeasurement;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.PairValue;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "it asks what the core does alone, and the Android app carries the view part beside it")
class WithoutTheViewPartNoFormIsDrawnTest {

    private static final class LitScreen implements ScreenPort {

        @Override
        public boolean hasDisplay() {
            return true;
        }

        @Override
        public PairValue measure(ScreenMetric metric, int display) {
            return PairValue.of(800, 600);
        }

        @Override
        public int displayCount() {
            return 1;
        }

        @Override
        public void acceptRootGob(GobValue root) {
        }

        @Override
        public void show(GobValue gob) {
            throw new AssertionError("nothing is drawn without the view part");
        }

        @Override
        public Optional<ScreenEvent> acceptNextEvent() {
            return Optional.empty();
        }

        @Override
        public TextMeasurement textMeasurement() {
            return ScreenPort.none().textMeasurement();
        }
    }

    private static final class PlatformDialogs implements WindowPort {

        @Override
        public boolean browse(String target) {
            return false;
        }

        @Override
        public List<String> chooseFiles(boolean forSaving, boolean allowingMany, Optional<String> suggestedName,
                Optional<String> title, List<String> filterPairs) {
            return List.of();
        }

        @Override
        public Optional<String> chooseDirectory(Optional<String> startingAt, Optional<String> title) {
            return Optional.empty();
        }

        @Override
        public Optional<int[]> chooseColour(Optional<int[]> suggested) {
            return Optional.empty();
        }

        @Override
        public Optional<String> askForPassword() {
            return Optional.of("from the platform");
        }
    }

    private static final class ConsoleTypedOnScreen implements ConsolePort {

        @Override
        public String readLine() {
            return "from the console";
        }

        @Override
        public String readHiddenLine() {
            return "hidden, from the console";
        }

        @Override
        public boolean isTypedOnScreen() {
            return true;
        }
    }

    private static String answerTo(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(new LitScreen()).withWindows(new PlatformDialogs())
                        .withConsole(new ConsoleTypedOnScreen()),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS).grant(HostService.CONSOLE));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("REQUEST-PASSWORD asks the platform's own dialog")
    void asksThePlatform() {
        assertThat(answerTo("request-password")).contains("from the platform");
    }

    @Test
    @DisplayName("INPUT reads the console, though its lines would be typed on the screen")
    void readsTheConsole() {
        assertThat(answerTo("input")).contains("from the console");
    }
}
