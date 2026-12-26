package dev.jebol.optional.curves;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AgreeingOnASecretFromTheSourceTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({"secp192k1, 24, 49", "secp224k1, 28, 57", "secp256k1, 32, 65",
            "bp256r1, 32, 65", "bp384r1, 48, 97", "bp512r1, 64, 129"})
    @DisplayName("two sides reach one secret, a coordinate wide, from points of two coordinates and a lead byte")
    void reachesTheSameSecretOnBothSides(String curve, int secretWidth, int pointWidth) {
        String source = """
                alice: ecdh/init none 'CURVE
                boban: ecdh/init none 'CURVE
                hers: ecdh/secret alice ecdh/public boban
                reduce [
                    hers = ecdh/secret boban ecdh/public alice
                    length? hers
                    length? ecdh/public alice
                    first ecdh/public alice
                ]""".replace("CURVE", curve);
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);

        assertThat(interpreter.display(interpreter.run(source)))
                .isEqualTo("[#(true) " + secretWidth + " " + pointWidth + " 4]");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"secp192r1, bp256r1", "secp256r1, secp256k1", "secp256k1, bp256r1"})
    @DisplayName("a point from another curve is not agreed with, even one as wide")
    void refusesAPointFromAnotherCurve(String ours, String theirs) {
        String source = """
                none? ecdh/secret ecdh/init none 'OURS ecdh/public ecdh/init none 'THEIRS"""
                .replace("OURS", ours).replace("THEIRS", theirs);
        Interpreter interpreter = AnInterpreter.create();

        assertThat(interpreter.display(interpreter.run(source))).isEqualTo("#(true)");
    }
}
