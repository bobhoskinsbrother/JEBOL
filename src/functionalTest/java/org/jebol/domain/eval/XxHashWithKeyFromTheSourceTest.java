package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class XxHashWithKeyFromTheSourceTest {

    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource(delimiter = '|', textBlock = """
            xxh3   | {key}                     | #{1EF2BFCDD493EBCF}
            xxh3   | #{}                       | #{0D8CD0D658DF022C}
            xxh3   | append/dup copy #{} 7 64  | #{D3C4D4914D4B13EC}
            xxh3   | append/dup copy #{} 7 65  | #{48AB8805B04BCA61}
            xxh3   | append/dup copy #{} 7 200 | #{092DCEFEE9712C07}
            xxh128 | {key}                     | #{D2AC43257457994F4CB6A17726976A08}
            xxh128 | #{}                       | #{CCFB49E7803488D58F0FF324C046D314}
            xxh128 | append/dup copy #{} 7 64  | #{68AC8892107C8208A4BC8613A597B15A}
            xxh128 | append/dup copy #{} 7 65  | #{3F0C679C0ADEF509125A573BE124A553}
            xxh128 | append/dup copy #{} 7 200 | #{2ACD6B1973EB2EDB2BD40C3D81168C64}
            """)
    @DisplayName("a keyed xxHash is the one a real 3.22.5 gives, either side of its sixty-four byte block")
    void keysAsRebolDoes(String method, String key, String expected) {
        assertThat(answerTo("checksum/with {abc} '" + method + " " + key)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} with a key of {1} bytes")
    @CsvSource({
            "xxh32, 0", "xxh32, 3", "xxh32, 63", "xxh32, 64", "xxh32, 65", "xxh32, 200",
            "xxh64, 0", "xxh64, 3", "xxh64, 63", "xxh64, 64", "xxh64, 65", "xxh64, 200",
            "xxh3, 0", "xxh3, 65", "xxh128, 0", "xxh128, 65"})
    @DisplayName("and each one is the HMAC of the hash CHECKSUM gives without a key")
    void isTheHmacOfTheUnkeyedHash(String method, int keyLength) {
        assertThat(answerTo("""
                key: append/dup copy #{} 7 LENGTH
                fitted: either 64 < length? key [checksum key 'METHOD] [copy key]
                append/dup fitted 0 64 - length? fitted
                mask: func [with [integer!]] [
                    fitted xor append/dup copy #{} with 64
                ]
                inner: checksum append mask 54 {abc} 'METHOD
                outer: checksum append mask 92 inner 'METHOD
                outer = checksum/with {abc} 'METHOD key"""
                .replace("METHOD", method).replace("LENGTH", String.valueOf(keyLength))))
                .isEqualTo("#(true)");
    }

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }
}
