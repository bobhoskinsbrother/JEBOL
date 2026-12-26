package dev.jebol.suite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SurfaceReportTest {

    @Test
    @DisplayName("lists a function with its arguments, the types each takes, and its refinements")
    void listsFunctionWithArgumentsTypesAndRefinements() {
        assertThat(SurfaceReport.listFunctions())
                .contains("shift | value<integer!> places<integer!> /logical")
                .hasSizeGreaterThan(200);
    }
}
