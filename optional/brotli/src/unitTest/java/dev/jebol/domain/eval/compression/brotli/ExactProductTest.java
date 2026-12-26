package dev.jebol.domain.eval.compression.brotli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class ExactProductTest {

    private static void agreesWithTheProcessor(double first, double second) {
        assertThat(ExactProduct.roundingError(first, second))
                .as("%s * %s", first, second)
                .isEqualTo(Math.fma(first, second, -(first * second)));
    }

    @Test
    @DisplayName("what a product loses to rounding is what the processor's own fused multiply-add says, on two hundred thousand pairs")
    void agreesOnRandomPairs() {
        Random random = new Random(20261223);
        for (int sample = 0; sample < 200_000; sample++) {
            agreesWithTheProcessor(
                    Math.scalb(random.nextDouble() - 0.5, random.nextInt(-200, 200)),
                    Math.scalb(random.nextDouble() - 0.5, random.nextInt(-200, 200)));
        }
    }

    @Test
    @DisplayName("and on the pairs where the last bit decides, and those that lose nothing")
    void agreesAtTheEdges() {
        double[] values = {0.0, 1.0, -1.0, 2.0, 0x1.0000_0000_0000_1p0, 0x1.ffff_ffff_ffff_fp0,
                0x1.0000_0000_0000_1p-53, 0x1.0000_02p0, 0x1.0000_01p0, 1.4426950408889634, 2.0355273740931033e-17};
        for (double first : values) {
            for (double second : values) {
                agreesWithTheProcessor(first, second);
            }
        }
    }
}
