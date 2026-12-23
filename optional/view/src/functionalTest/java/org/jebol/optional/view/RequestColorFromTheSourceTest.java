package org.jebol.optional.view;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Conclusion;
import org.jebol.application.Interpreter;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.host.WindowPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RequestColorFromTheSourceTest {

    private Interpreter waiting;

    private record ColourDialog(Optional<int[]> chosen, Runnable whileOpen) implements WindowPort {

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
            whileOpen.run();
            return chosen;
        }

        @Override
        public Optional<String> askForPassword() {
            return Optional.empty();
        }
    }

    private static Interpreter interpreterWhoseOperatorChooses(Optional<int[]> chosen) {
        return interpreterWhoseOperatorChooses(chosen, () -> {
        });
    }

    private static Interpreter interpreterWhoseOperatorChooses(Optional<int[]> chosen, Runnable whileOpen) {
        return Interpreter.createOn(
                AnInterpreter.standardPorts().withWindows(new ColourDialog(chosen, whileOpen)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.WINDOWS));
    }

    private static String answerFrom(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the colour the operator chooses comes back as a tuple")
    void returnsTheChosenColour() {
        assertThat(answerFrom(interpreterWhoseOperatorChooses(Optional.of(new int[] {10, 20, 30})), "request-color"))
                .isEqualTo("10.20.30");
    }

    @Test
    @DisplayName("declining the dialog is none, and raises nothing")
    void returnsNoneWhenDeclined() {
        assertThat(answerFrom(interpreterWhoseOperatorChooses(Optional.empty()), "request-color")).isEqualTo("_");
    }

    @Test
    @DisplayName("a colour that comes after the host cancelled the run never reaches the script")
    void endsWithTheRunThatWasCancelled() {
        waiting = interpreterWhoseOperatorChooses(Optional.of(new int[] {10, 20, 30}), () -> waiting.cancel());

        assertThat(waiting.run("chosen: none chosen: request-color").conclusion()).isEqualTo(Conclusion.CANCELLED);
        assertThat(answerFrom(waiting, "chosen")).isEqualTo("_");
    }

    @Test
    @DisplayName("without the windows grant it raises no-service")
    void raisesWithoutTheGrant() {
        assertThat(answerFrom(AnInterpreter.create(), "failure: try [request-color] failure/id"))
                .isEqualTo("no-service");
    }

    @Test
    @DisplayName("there is no /RGB16 refinement, as R3 has none")
    void hasNoSixteenBitRefinement() {
        assertThat(answerFrom(AnInterpreter.create(), "failure: try [request-color/rgb16] failure/id"))
                .isEqualTo("no-refine");
    }

    @Test
    @DisplayName("/DEFAULT is the one refinement it declares")
    void declaresDefault() {
        RequestColorNative definition = new RequestColorNative(new GrantedServices());

        assertThat(definition.nativeName()).isEqualTo("request-color");
        assertThat(definition.refinementsDeclaredApart()).isEqualTo(Set.of("default"));
    }
}
