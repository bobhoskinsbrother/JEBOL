package dev.jebol.domain.eval.bincode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class HalfFloatsTest {

    private static final int EVERY_HALF = 0x1_0000;
    private static final int MAGNITUDE = 0x7FFF;

    @Nested
    @DisplayName("a half-precision value widened to a float")
    class Widening {

        @Test
        @DisplayName("agrees with the JDK on all 65536 half values")
        void widensEveryHalf() {
            for (int bits = 0; bits < EVERY_HALF; bits++) {
                short half = (short) bits;
                assertThat(Float.floatToRawIntBits(HalfFloats.asFloat(half)))
                        .isEqualTo(Float.floatToRawIntBits(Float.float16ToFloat(half)));
            }
        }
    }

    @Nested
    @DisplayName("a float cut to half precision")
    class Cutting {

        private static int nearestHalfNoFurtherFromZero(float value) {
            int rounded = Float.floatToFloat16(value) & 0xFFFF;
            boolean roundedAway = Math.abs(Float.float16ToFloat((short) rounded)) > Math.abs(value);
            return roundedAway ? rounded - 1 : rounded;
        }

        private static void assertCut(float value) {
            assertThat(HalfFloats.cutToHalf(value))
                    .as("%s", value)
                    .isEqualTo(nearestHalfNoFurtherFromZero(value));
        }

        @Test
        @DisplayName("gives back the half it came from")
        void roundTripsEveryHalf() {
            for (int bits = 0; bits < EVERY_HALF; bits++) {
                float widened = HalfFloats.asFloat((short) bits);
                if (!Float.isNaN(widened)) {
                    assertThat(HalfFloats.cutToHalf(widened)).isEqualTo(bits);
                }
            }
        }

        @Test
        @DisplayName("is the nearest half towards zero, for the four floats around every half")
        void cutsTheNeighboursOfEveryHalf() {
            for (int bits = 0; bits < EVERY_HALF; bits++) {
                float widened = Float.float16ToFloat((short) bits);
                if (Float.isNaN(widened)) {
                    continue;
                }
                for (float nearby : new float[] {
                        Math.nextDown(widened),
                        Math.nextUp(widened),
                        Math.nextDown(Math.nextDown(widened)),
                        Math.nextUp(Math.nextUp(widened)) }) {
                    assertCut(nearby);
                }
            }
        }

        @Test
        @DisplayName("is the nearest half towards zero, for a quarter of a million random floats")
        void cutsRandomFloats() {
            Random random = new Random(20261012);
            for (int sample = 0; sample < 250_000; sample++) {
                float value = Float.intBitsToFloat(random.nextInt());
                if (!Float.isNaN(value)) {
                    assertCut(value);
                }
            }
        }

        @Test
        @DisplayName("stops at 65504 for every finite number past it")
        void stopsAtTheLargestHalf() {
            for (float value : new float[] {65504f, 65519f, 65520f, 65536f, Float.MAX_VALUE}) {
                assertThat(HalfFloats.cutToHalf(value)).isEqualTo(0x7BFF);
                assertThat(HalfFloats.cutToHalf(-value)).isEqualTo(0xFBFF);
            }
        }

        @Test
        @DisplayName("keeps an infinity, and the sign of a zero")
        void keepsInfinityAndTheSignOfZero() {
            assertThat(HalfFloats.cutToHalf(Float.POSITIVE_INFINITY)).isEqualTo(0x7C00);
            assertThat(HalfFloats.cutToHalf(Float.NEGATIVE_INFINITY)).isEqualTo(0xFC00);
            assertThat(HalfFloats.cutToHalf(0.0f)).isZero();
            assertThat(HalfFloats.cutToHalf(-0.0f)).isEqualTo(0x8000);
        }

        @Test
        @DisplayName("is the one half R3 writes for every float that is not a number")
        void writesOneNotANumber() {
            for (int bits : new int[] {0x7FC0_0000, 0x7F80_0001, 0x7FFF_FFFF, 0xFFC0_0001, 0xFFFF_FFFF}) {
                assertThat(HalfFloats.cutToHalf(Float.intBitsToFloat(bits)) & MAGNITUDE).isEqualTo(0x7E00);
            }
        }
    }
}
