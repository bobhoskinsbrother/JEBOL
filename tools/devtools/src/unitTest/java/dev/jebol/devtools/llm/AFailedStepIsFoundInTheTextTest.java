package dev.jebol.devtools.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AFailedStepIsFoundInTheTextTest {

    private static final StepLines STEPS = new StepLines("""
            fill entry "Ann"
            click "Add"  click
                "Delete"
            expect [
                empty? notes
            ]
            """);
    private static final StepLines TESTS = new StepLines("""
            Rebol [title: "Two tests"]

            test "one" [
                click "Add"
            ]
            test "two" [
                click "Add"
                click "Delete"
            ]
            """);

    @Test
    @DisplayName("a step is told by the line it begins on, with the text of that line")
    void findsTheLineOfAStep() {
        assertThat(STEPS.findStep(1).map(SourceLine::describe)).hasValueSatisfying(line -> assertThat(line).startsWith("line 1: fill entry"));
        assertThat(STEPS.findStep(6).map(SourceLine::describe)).hasValueSatisfying(line -> assertThat(line).startsWith("line 2: click"));
        assertThat(STEPS.findStep(8).map(SourceLine::describe)).contains("line 4: expect [");
    }

    @Test
    @DisplayName("a step of a test is told by its line in the file the test is in")
    void findsTheLineOfAStepOfATest() {
        assertThat(TESTS.findStepOfTest("one", 1).map(SourceLine::describe)).hasValueSatisfying(line -> assertThat(line).startsWith("line 4: click"));
        assertThat(TESTS.findStepOfTest("two", 3).map(SourceLine::describe)).hasValueSatisfying(line -> assertThat(line).startsWith("line 8: click"));
    }

    @Test
    @DisplayName("what is not in the text has no line")
    void tellsNothingOfWhatIsNotThere() {
        assertThat(TESTS.findStepOfTest("three", 1)).isEmpty();
        assertThat(new StepLines("click [").findStep(1)).isEmpty();
    }
}
