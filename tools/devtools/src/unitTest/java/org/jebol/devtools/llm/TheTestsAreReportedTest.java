package org.jebol.devtools.llm;

import org.jebol.devtools.llm.AppUser.Doing;
import org.jebol.devtools.llm.AppUser.How;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class TheTestsAreReportedTest {

    private static final String FILE = "tests/notes.reb";
    private static final TestOutcome PASSED = new TestOutcome("a note is kept", "", 0, 230, "");
    private static final TestOutcome FAILED = new TestOutcome("a note goes", "there is no \"Go\"", 3, 1010, "Window 1\n");

    private final TestReport report = new TestReport();

    @Test
    @DisplayName("the counts come first, then each failure with its line and the windows, then what passed")
    void tellsFailuresBeforePasses() {
        report.add(FILE, PASSED, Optional.empty());
        report.add(FILE, FAILED, Optional.of("line 9: click"));

        assertThat(report.hasPassed()).isFalse();
        assertThat(report.describe()).isEqualTo("""
                1 passed, 1 failed, in 0.0 s

                FAILED tests/notes.reb "a note goes", 1.0 s
                  line 9: click
                  there is no "Go"
                Window 1

                passed tests/notes.reb "a note is kept", 0.2 s""");
    }

    @Test
    @DisplayName("a report with nothing failed has passed")
    void passes() {
        report.add(FILE, PASSED, Optional.empty());

        assertThat(report.hasPassed()).isTrue();
        assertThat(report.describe()).startsWith("1 passed, 0 failed, in ");
    }

    @Test
    @DisplayName("the test the app stopped in has failed, and those after it, there and in the other files, are told as not run")
    void tellsWhatWasNotRun() {
        report.addUnfinished(FILE, new Doing(List.of("a note is kept", "a note goes", "a note is found"),
                List.of(PASSED), How.APP_STOPPED), "Run 1 is stopped.");
        report.leaveAtStop();
        report.leaveOut("other.reb");

        assertThat(report.hasPassed()).isFalse();
        assertThat(report.describe().lines()).contains(
                "0 passed, 1 failed, 2 not run, in 0.0 s",
                """
                FAILED tests/notes.reb "a note goes", 0.0 s""",
                "  The app stopped in the middle of it. Run 1 is stopped.",
                """
                not run: tests/notes.reb "a note is found", tests/other.reb.""",
                "The app is left where it stopped: look and evaluate work inside it.");
    }
}
