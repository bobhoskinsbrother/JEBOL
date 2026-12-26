package dev.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OneInterpreterForManyCasesKeepsThemApartTest {

    private final InterpreterForManyCases cases = new InterpreterForManyCases();

    @Test
    @DisplayName("a word one case set has no value in the next")
    void forgetsWordsOfCase() {
        assertThat(cases.display("made-here: 5 made-here")).isEqualTo("5");
        assertThat(cases.display("value? 'made-here")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("a word of the library that one case set does its own work in the next, whichever words those were")
    void restoresLibraryWords() {
        assertThat(cases.display("add: in: get: set: foreach: words-of: either: value?: unset: 1 add")).isEqualTo("1");
        assertThat(cases.display("add 2 3")).isEqualTo("5");
        assertThat(cases.display("value? 'foreach")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a case that fails is forgotten as one that succeeds is")
    void forgetsWordsOfFailedCase() {
        cases.display("made-here: 5 1 / 0");
        assertThat(cases.display("value? 'made-here")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("what one case locks is open in the next")
    void locksNothingForNextCase() {
        cases.display("protect 'add");
        assertThat(cases.display("add: 7 add")).isEqualTo("7");
    }

    @Test
    @DisplayName("each case prints to the output given")
    void printsToOutput() {
        List<String> printed = new ArrayList<>();
        InterpreterForManyCases printing = new InterpreterForManyCases(printed::add);
        printing.display("print 1");
        printing.display("print 2");
        assertThat(String.join("", printed)).isEqualTo("1\n2\n");
    }
}
