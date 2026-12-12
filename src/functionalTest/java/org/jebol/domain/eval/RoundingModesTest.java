package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RoundingModesTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String across(String mode) {
        return answerTo("mold reduce ["
                + "round" + mode + " 1.5 round" + mode + " 2.5 "
                + "round" + mode + " -1.5 round" + mode + " -2.5 "
                + "round" + mode + " 1.4 round" + mode + " 1.6 "
                + "round" + mode + " -1.4]");
    }

    @Test
    @DisplayName("the default takes a half away from zero")
    void theDefaultGoesAwayFromZero() {
        assertThat(across("")).isEqualTo("\"[2.0 3.0 -2.0 -3.0 1.0 2.0 -1.0]\"");
    }

    @Test
    @DisplayName("/down truncates towards zero")
    void downTruncates() {
        assertThat(across("/down")).isEqualTo("\"[1.0 2.0 -1.0 -2.0 1.0 1.0 -1.0]\"");
    }

    @Test
    @DisplayName("/floor goes towards negative, which /down does not")
    void floorIsNotDown() {
        assertThat(across("/floor")).isEqualTo("\"[1.0 2.0 -2.0 -3.0 1.0 1.0 -2.0]\"");
    }

    @Test
    @DisplayName("/ceiling goes towards positive")
    void ceilingGoesUp() {
        assertThat(across("/ceiling")).isEqualTo("\"[2.0 3.0 -1.0 -2.0 2.0 2.0 -1.0]\"");
    }

    @Test
    @DisplayName("/even sends a half to the even side")
    void evenGoesToEven() {
        assertThat(across("/even")).isEqualTo("\"[2.0 2.0 -2.0 -2.0 1.0 2.0 -1.0]\"");
    }

    @Test
    @DisplayName("/half-down sends a half towards zero and rounds the rest normally")
    void halfDownOnlyChangesHalves() {
        assertThat(across("/half-down")).isEqualTo("\"[1.0 2.0 -1.0 -2.0 1.0 2.0 -1.0]\"");
    }

    @Test
    @DisplayName("/half-ceiling sends a half towards positive")
    void halfCeilingOnlyChangesHalves() {
        assertThat(across("/half-ceiling"))
                .isEqualTo("\"[2.0 3.0 -1.0 -2.0 1.0 2.0 -1.0]\"");
    }

    @Test
    @DisplayName("/to is unaffected by the modes being added")
    void scaleStillWorks() {
        assertThat(answerTo("mold reduce [round/to 1.234 0.01 round/to 17 5]"))
                .isEqualTo("\"[1.23 15]\"");
    }

    @Test
    @DisplayName("/to rounds to a multiple by the mode given with it, as R3's Round_Dec does")
    void aScaleKeepsTheMode() {
        assertThat(answerTo("""
                reduce [round/to/down 7.9 2  round/to/even 5.0 2  round/to/half-ceiling -2.5 1
                    round/to/down 7.9 2.0  round/to/floor -7.1 2]"""))
                .isEqualTo("[6 4 -2 6.0 -8]");
    }

    @Test
    @DisplayName("a percent rounds to whole percents, and stays a percent rounded to a decimal")
    void aPercentRoundsToWholePercents() {
        assertThat(answerTo("reduce [round 12.5%  round/down 12.5%  round/to 12.5% 0.1  round/to 1.26 10%]"))
                .isEqualTo("[13% 12% 10% 130%]");
    }

    @Test
    @DisplayName("a pair rounds each part by the mode and to the scale, and a scale of nothing leaves it")
    void aPairRoundsEachPart() {
        assertThat(answerTo("""
                reduce [round/floor -1.5x1.5  round/even 2.5x3.5  round/to/down 3.3x7.7 2
                    round/to 1.5x2.5 0.5  round/to 3.3x7.7 0  round/to/ceiling 1.1x-1.1 0.5]"""))
                .isEqualTo("[-2x1 2x4 2x6 1.5x2.5 3.3x7.7 1.5x-1]");
    }

    @Test
    @DisplayName("within ten units in the last place of a half is a half, and a scale below the last place leaves it")
    void aHalfIsTolerant() {
        assertThat(answerTo("reduce [round 0.49999999999999994  round 0.4999999999999  round/to 1.234e300 1e-300]"))
                .isEqualTo("[1.0 0.0 1.234e300]");
    }

    @Test
    @DisplayName("a scale too small to be normal goes through R3's subnormal arithmetic, which gives nothing here")
    void aSubnormalScaleFollowsTheC() {
        assertThat(answerTo("round/to 1e-320 1e-321")).isEqualTo("0.0");
    }
}
