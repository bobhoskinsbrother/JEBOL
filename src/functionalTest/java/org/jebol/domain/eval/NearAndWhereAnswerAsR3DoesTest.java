package org.jebol.domain.eval;

import org.jebol.suite.RefusalsRecordedFromR3;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class NearAndWhereAnswerAsR3DoesTest {

    private static final RefusalsRecordedFromR3 RECORDED = RefusalsRecordedFromR3.NEAR_AND_WHERE;

    private static final int RECORDED_CASES = 622;

    private static final int CASES_IN_OPTIONAL_PARTS = 48;

    @TestFactory
    @DisplayName("every refusal answers r3's id, near and where")
    Stream<DynamicTest> locatesEveryRefusalAsR3Does() {
        List<RefusalsRecordedFromR3.Refusal> refusals = RECORDED.thoseTheCoreAnswers();
        assertThat(RECORDED.all()).hasSize(RECORDED_CASES);
        assertThat(refusals).hasSize(RECORDED_CASES - CASES_IN_OPTIONAL_PARTS);
        return refusals.stream().map(refusal -> DynamicTest.dynamicTest(refusal.source(),
                () -> assertThat(RECORDED.answerTo(refusal.source())).isEqualTo(refusal.answer())));
    }
}
