package org.jebol.domain.eval.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TheCurvesOfRebolsBulkTest extends EveryCarriedCurveObeysTheGroupLaws {

    @Test
    @DisplayName("with this part every curve with two coordinates R3's Bulk product names is carried")
    void carriesEveryCurveOfRebolsBulk() {
        assertThat(CarriedCurves.names())
                .containsExactlyInAnyOrder("secp192r1", "secp224r1", "secp256r1", "secp384r1",
                        "secp521r1", "secp192k1", "secp224k1", "secp256k1", "bp256r1", "bp384r1", "bp512r1");
    }
}
