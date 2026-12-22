package org.jebol.domain.eval;

import org.jebol.suite.RefusalsRecordedFromR3;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorArgumentsAnswerAsR3DoesTest {

    private static final RefusalsRecordedFromR3 RECORDED = RefusalsRecordedFromR3.ERROR_ARGUMENTS;

    private static final int RECORDED_CASES = 1175;

    private static final int CASES_IN_OPTIONAL_PARTS = 48;

    @TestFactory
    @DisplayName("every error carries r3's id and arguments")
    Stream<DynamicTest> carriesArgumentsAsR3Does() {
        List<RefusalsRecordedFromR3.Refusal> refusals = RECORDED.thoseTheCoreAnswers();
        assertThat(RECORDED.all()).hasSize(RECORDED_CASES);
        assertThat(refusals).hasSize(RECORDED_CASES - CASES_IN_OPTIONAL_PARTS);
        return refusals.stream().map(refusal -> DynamicTest.dynamicTest(refusal.source(),
                () -> assertThat(RECORDED.answerTo(refusal.source())).isEqualTo(refusal.answer())));
    }
}
