package dev.jebol.optional.ciphers;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CryptPortChaChaWithPoly1305FromTheSourceTest {

    private static final String CLIENT_KEY =
            "#{438D7027FD611C1A5CD532D1151665EA3BB925CF1F37453C109790B604E7A0C4}";

    private static final String CLIENT_VECTOR = "#{9F45E14C213A3719186DDF50}";

    private static final String HEADER = "#{000000000000000016030300 10}";

    private static final String MESSAGE = "#{1400000C89F6A49D54518857D140BE74}";

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String seal(String direction, String vector,
                               String header, String message) {

        return answerTo(String.format("""
                p: open crypt:chacha20-poly1305%s
                modify p 'key %s
                modify p 'iv %s
                write p %s
                write p %s
                reduce [enbase/flat read p 16 enbase/flat take p 16]""", direction, CLIENT_KEY, vector, header, message));
    }

    @Test
    @DisplayName("a record enciphered, and its tag after it")
    void enciphersARecordAndPutsItsTagAfterIt() {
        assertThat(seal("", CLIENT_VECTOR, HEADER, MESSAGE)).isEqualTo("""
                ["AE84B0499E0B7837027C6FD712A68894" \
                "3604F4477DCA0C6856559D1DD2EEC03C"]""");
    }

    @Test
    @DisplayName("and the far end deciphers it and computes the same tag")
    void letsTheFarEndDecipherItAndComputeTheSameTag() {
        assertThat(seal("#decrypt", CLIENT_VECTOR, HEADER,
                "#{AE84B0499E0B7837027C6FD712A68894}")).isEqualTo("""
                ["1400000C89F6A49D54518857D140BE74" \
                "3604F4477DCA0C6856559D1DD2EEC03C"]""");
    }

    @Test
    @DisplayName("eight header bytes and nine derive the same nonce")
    void eightHeaderBytesAndNineDeriveTheSameNonce() {
        String ofEight = seal("", CLIENT_VECTOR,
                "copy/part #{0102030405060708090A} 8", MESSAGE);
        String ofNine = seal("", CLIENT_VECTOR,
                "copy/part #{0102030405060708090A} 9", MESSAGE);
        assertThat(ofEight).isEqualTo("""
                ["3EFAE7A81ED417E6B95D6B3F36C20ECA" \
                "D9B96245FE9EE3EEAD6F0D3108BAA3EA"]""");
        assertThat(ofNine).isEqualTo("""
                ["3EFAE7A81ED417E6B95D6B3F36C20ECA" \
                "16A402F21B68812E9F88C16D00185351"]""");
    }

    @Test
    @DisplayName("a short header is folded into the tail, not the front")
    void foldsAShortHeaderIntoTheTail() {
        assertThat(seal("", CLIENT_VECTOR,
                "copy/part #{0102030405060708090A} 7", MESSAGE)).isEqualTo("""
                ["EB9B9791C05FCA9FB0F80D67A31E61BB" \
                "AC781CCBC9BADA64E3E1004118B9F934"]""");
        assertThat(seal("", CLIENT_VECTOR,
                "#{000102030405060708090A0B0C0D0E0F10}", MESSAGE)).isEqualTo("""
                ["EB9B9791C05FCA9FB0F80D67A31E61BB" \
                "19A12C8955885DAB99A6D3A3130D4A96"]""");
    }

    @Test
    @DisplayName("a header of one byte, and of two")
    void takesAHeaderOfOneByteAndOfTwo() {
        assertThat(seal("", CLIENT_VECTOR,
                "copy/part #{0102030405060708090A} 1", MESSAGE)).isEqualTo("""
                ["E774CCE3BF9C2F420573EEFEB8B2852B" \
                "3817738484399147EC3DF5302C888AAC"]""");
        assertThat(seal("", CLIENT_VECTOR,
                "copy/part #{0102030405060708090A} 2", MESSAGE)).isEqualTo("""
                ["DFCBC35C2E7BEBE69FD421AE81ADDE05" \
                "AE4EB59DA1AE7F949686389051A44744"]""");
    }

    @Test
    @DisplayName("and no starting vector at all is a vector of noughts")
    void takesNoStartingVectorAsAVectorOfNoughts() {
        assertThat(answerTo(String.format("""
                p: open crypt:chacha20-poly1305
                modify p 'key %s
                write p #{0000000000000000}
                write p %s
                reduce [enbase/flat read p 16 enbase/flat take p 16]""", CLIENT_KEY, MESSAGE))).isEqualTo("""
                ["72503FABADC107839C17B07770C46301" \
                "47D6CB2D8B5249F734B02DB89B2BEDAF"]""");
    }

    @Test
    @DisplayName("a header with no message has a tag and nothing to read")
    void tagsAHeaderWithNoMessageAndLeavesNothingToRead() {
        assertThat(answerTo(String.format("""
                p: open crypt:chacha20-poly1305
                modify p 'key %s
                modify p 'iv %s
                write p %s
                reduce [read p enbase/flat take p 16]""", CLIENT_KEY, CLIENT_VECTOR, HEADER))).isEqualTo("""
                [_ "18D837E8A06F1C9B8BE1EFC280E17232"]""");
    }

    @Test
    @DisplayName("a header of no bytes is not a header, and swallows the message")
    void ignoresAHeaderOfNoBytes() {
        assertThat(answerTo(String.format("""
                p: open crypt:chacha20-poly1305
                modify p 'key %s
                modify p 'iv %s
                write p #{}
                write p %s
                read p""", CLIENT_KEY, CLIENT_VECTOR, MESSAGE)))
                .isEqualTo("_");
    }

    @Test
    @DisplayName("the catalogue names it, and it is the twenty-ninth")
    void appearsInTheCatalogue() {
        assertThat(answerTo(
                "true? find system/catalog/ciphers 'chacha20-poly1305"))
                .isEqualTo("#(true)");
    }
}
