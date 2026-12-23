package org.jebol.suite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

public abstract class RefusalsOfAnOptionalPartsNatives {

    protected abstract int howManyRecorded();

    @TestFactory
    @DisplayName("every refusal of the part's natives carries r3's id and arguments")
    Stream<DynamicTest> carriesArgumentsAsR3Does() {
        return judgeEach(RefusalsRecordedFromR3.ERROR_ARGUMENTS);
    }

    @TestFactory
    @DisplayName("every refusal of the part's natives answers r3's id, near and where")
    Stream<DynamicTest> locatesRefusalAsR3Does() {
        return judgeEach(RefusalsRecordedFromR3.NEAR_AND_WHERE);
    }

    private Stream<DynamicTest> judgeEach(RefusalsRecordedFromR3 recorded) {
        List<RefusalsRecordedFromR3.Refusal> refusals = recorded.thoseAnsweredFrom(getClass().getPackageName());
        assertThat(refusals).hasSize(howManyRecorded());
        return refusals.stream().map(refusal -> DynamicTest.dynamicTest(refusal.source(),
                () -> assertThat(recorded.answerTo(refusal.source())).isEqualTo(refusal.answer())));
    }
}
