package dev.jebol.domain.eval.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WeierstrassCurveFromTheSourceTest extends EveryCarriedCurveObeysTheGroupLaws {

    @Test
    @DisplayName("the core carries the five curves with two coordinates that R3's Core product has")
    void carriesTheFiveOfRebolsCore() {
        assertThat(CarriedCurves.names())
                .containsExactlyInAnyOrder("secp192r1", "secp224r1", "secp256r1", "secp384r1", "secp521r1");
    }
}
