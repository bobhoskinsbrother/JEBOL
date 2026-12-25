package org.jebol.devtools.llm;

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
        assertThat(STEPS.describeStep(1)).hasValueSatisfying(line -> assertThat(line).startsWith("line 1: fill entry"));
        assertThat(STEPS.describeStep(6)).hasValueSatisfying(line -> assertThat(line).startsWith("line 2: click"));
        assertThat(STEPS.describeStep(8)).contains("line 4: expect [");
    }

    @Test
    @DisplayName("a step of a test is told by its line in the file the test is in")
    void findsTheLineOfAStepOfATest() {
        assertThat(TESTS.describeStepOfTest("one", 1)).hasValueSatisfying(line -> assertThat(line).startsWith("line 4: click"));
        assertThat(TESTS.describeStepOfTest("two", 3)).hasValueSatisfying(line -> assertThat(line).startsWith("line 8: click"));
    }

    @Test
    @DisplayName("what is not in the text has no line")
    void tellsNothingOfWhatIsNotThere() {
        assertThat(TESTS.describeStepOfTest("three", 1)).isEmpty();
        assertThat(new StepLines("click [").describeStep(1)).isEmpty();
    }
}
