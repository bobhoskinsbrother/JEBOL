package org.jebol.optional.ciphers;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CipherCatalogueFromTheSourceTest {

    private static final String AES_128_KEY = "#{2B7E151628AED2A6ABF7158809CF4F3C}";

    private static final String VECTOR = "#{000102030405060708090A0B0C0D0E0F}";

    private static final String NIST_BLOCK = "#{6BC1BEE22E409F96E93D7E117393172A}";

    private static final String COUNTING_BLOCK = "#{00112233445566778899AABBCCDDEEFF}";

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String runThrough(String algorithm, String key,
                                     String vector, String data) {

        return answerTo(String.format("""
                p: open make port! [scheme: 'crypt algorithm: '%s]
                modify p 'key %s
                modify p 'init-vector %s
                write p %s
                either binary? r: read p [enbase/flat r 16] [mold r]""", algorithm, key, vector, data));
    }

    @Test
    @DisplayName("the catalogue names what this build serves, and every one opens")
    void namesWhatThisBuildServesInTheCatalogue() {
        assertThat(answerTo("mold/flat system/catalog/ciphers")).isEqualTo("""
                {[aes-128-ecb aes-192-ecb aes-256-ecb aes-128-cbc aes-192-cbc \
                aes-256-cbc aes-128-ccm aes-192-ccm aes-256-ccm \
                aes-128-gcm aes-192-gcm aes-256-gcm \
                camellia-128-ecb camellia-192-ecb camellia-256-ecb \
                camellia-128-cbc camellia-192-cbc camellia-256-cbc \
                camellia-128-ccm camellia-192-ccm camellia-256-ccm \
                camellia-128-gcm camellia-192-gcm camellia-256-gcm \
                aria-128-ecb aria-192-ecb aria-256-ecb \
                aria-128-cbc aria-192-cbc aria-256-cbc \
                aria-128-ccm aria-192-ccm aria-256-ccm \
                aria-128-gcm aria-192-gcm aria-256-gcm \
                chacha20 chacha20-poly1305 \
                des_ecb des3_ecb des_cbc des3_cbc]}""");
        assertThat(answerTo("""
                every-one-opens: true
                foreach named system/catalog/ciphers [
                    unless port? try [open make port! [scheme: 'crypt algorithm: named]] [
                        every-one-opens: false
                    ]
                ]
                every-one-opens""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("AES in cipher block chaining, at all three key widths")
    void aesInCipherBlockChaining() {
        assertThat(runThrough("AES-128-CBC", AES_128_KEY, VECTOR, NIST_BLOCK))
                .isEqualTo("\"7649ABAC8119B246CEE98E9B12E9197D\"");
        assertThat(runThrough("AES-192-CBC",
                "#{8E73B0F7DA0E6452C810F32B809079E562F8EAD2522C6B7B}",
                VECTOR, NIST_BLOCK))
                .isEqualTo("\"4F021DB243BC633D7178183A9FA071E8\"");
        assertThat(runThrough("AES-256-CBC",
                "#{603DEB1015CA71BE2B73AEF0857D77811F352C073B6108D72D9810A30914DFF4}",
                VECTOR, NIST_BLOCK))
                .isEqualTo("\"F58C4C04D6E5F1BA779EABFB5F7BFBD6\"");
    }

    @Test
    @DisplayName("every cipher in the catalogue decrypts what it encrypted")
    void decryptsWhatEveryCipherEncrypted() {
        assertThat(answerTo(String.format("""
                key: #{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}
                vec: #{0F0E0D0C0B0A09080706050403020100}
                plain: %s
                every-one: true
                foreach named system/catalog/ciphers [
                    if named <> 'chacha20-poly1305 [
                        c: open make port! [scheme: 'crypt algorithm: named]
                        modify c 'key key   modify c 'init-vector vec
                        write c plain
                        sealed: read c
                        d: open make port! [scheme: 'crypt algorithm: named]
                        modify d 'direction 'decrypt
                        modify d 'key key   modify d 'init-vector vec
                        write d sealed
                        unless equal? plain read d [every-one: false]
                    ]
                ]
                every-one""", NIST_BLOCK))).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("and the cipher text between is what a real 3.22.5 writes")
    void writesTheCipherTextARealRebolWrites() {
        assertThat(answerTo(String.format("""
                key: #{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}
                vec: #{0F0E0D0C0B0A09080706050403020100}
                collect [
                    foreach named system/catalog/ciphers [
                        if named <> 'chacha20-poly1305 [
                            c: open make port! [scheme: 'crypt algorithm: named]
                            modify c 'key key   modify c 'init-vector vec
                            write c %s
                            keep enbase/flat read c 16
                        ]
                    ]
                ]""", NIST_BLOCK))).isEqualTo("""
                ["47C58D5E21CAAF840D015B7D9B910981" "1B58BC54CD0CB07A1C91B8D25339DA3B" \
                "E0A8F50EC76A04D5A96A175AA870EF63" "AA061FD394A67EAA4A88F12851E5C324" \
                "72B543B75FF6D542B05B6E61C809BA2D" "3225DA78CABFF85445AD4030B03EC0F3" \
                "132B32AF1069BD5B1DAAB020A7534E3C" "6A916607CD6A0894CEF26120A0A91DB9" \
                "713C386454B0C9EE7A508C441FF647C1" "F564FDD8D4BD3334450A156219775678" \
                "04B9EEE104E50ABD4CCD0452CD726D68" "D0112CE3234FCAAD35588AA9B22EE0B7" \
                "C25A3B717B03A5AD10FFA2EAD77CC0A7" "19D1888B53D612C38E795158E3FC1B11" \
                "749F3696F3AAD3C89ECEC548015F6B68" "4BCE2AB9FCC991B24BCA0E5E02F5A28B" \
                "7C0DEBB298FB5054CBFAF40D1321A4B8" "9AC80C9B6327573183277FAE27DCE33F" \
                "37C140C3F7382E25F7D50B8C9882EE49" "CF3DD51C019D90BCBD4A92224CE2D1DD" \
                "1AAEB76095519FE132D5E625E2E40919" "DBCA6BB633A1E8FE0F974DF85B803893" \
                "14FD9BDD0561F9FCBF84AAB5D4ADC5F0" "AFB8D5A6C4CCC646325BA0B1CEADDA39" \
                "8884337D54D724C4635408A4AC470D59" "D279869BF90140CAF3BCE287ECC57FA6" \
                "7793C7E1E026B02E089102C2D0C1C4B3" "A41F5C17165211CF9B1AF913C157E6E4" \
                "A8969DC2BE8A52AF306A4B4EADD9A759" "64F214ADB7EE08A9BFDD1D3DEF014591" \
                "4A6D751FEF7BAD2F55119D1DC0BFE0A5" "F424E882E860F9CC1068F2A82F793169" \
                "0C5EF4C456CE2B925890FEF87C62FDF7" "8E09EDE2A648F92884DE76ADCD5823BD" \
                "29C66991D0DA8F7EC458CEAA377AB9E3" "C2A9DF8384C2FF85F9662F6F39933C4C" \
                "1A4E8E57D67F11A342CE26E09D4643F9" "7D137E0C6D62961C761D7681A7FEBF3E" \
                "53B9D08B5D6920D0197C8F4A4A24EADE" "B42A4FD9CCE368FA8056006CAB43FD42" \
                "D281EE596286E734621AB658E489B9F5"]""");
    }

    @Test
    @DisplayName("no vector is a vector of noughts, so the first block matches codebook")
    void takesNoVectorAsAVectorOfNoughts() {
        assertThat(runThrough("AES-128-CBC", AES_128_KEY, "none", NIST_BLOCK))
                .isEqualTo(runThrough("AES-128-ECB", AES_128_KEY, "none", NIST_BLOCK));
    }

    @Test
    @DisplayName("a short vector is padded and a long one truncated")
    void padsAShortVectorAndTruncatesALongOne() {
        assertThat(runThrough("AES-128-CBC", AES_128_KEY, "#{0001}", NIST_BLOCK))
                .isEqualTo("\"EA1DBA6D8E336C34D4D584FB032B4021\"");
        assertThat(runThrough("AES-128-CBC", AES_128_KEY,
                "#{000102030405060708090A0B0C0D0E0FFF}", NIST_BLOCK))
                .isEqualTo("\"7649ABAC8119B246CEE98E9B12E9197D\"");
    }

    @Test
    @DisplayName("ChaCha20 takes its counter from the end of the vector")
    void chaCha20TakesItsCounterFromTheEndOfTheVector() {
        String key =
                "#{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}";
        String nonceAndCounter = "#{000000090000004A0000000000000001}";
        assertThat(runThrough("chacha20", key, nonceAndCounter,
                "#{00000000000000000000000000000000}"))
                .isEqualTo("\"10F1E7E4D13B5915500FDD1FA32071C4\"");
        assertThat(runThrough("chacha20", key, "none",
                "#{00000000000000000000000000000000}"))
                .isEqualTo("\"39FD2B7DD9C5196A8DBD0377B8DC4A49\"");
    }

    @Test
    @DisplayName("and it pads to sixteen although it has no block to fill")
    void chaCha20PadsToSixteenAlthoughItHasNoBlock() {
        assertThat(answerTo("""
                p: open make port! [scheme: 'crypt algorithm: 'chacha20]
                modify p 'key #{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}
                modify p 'init-vector #{000000090000004A0000000000000001}
                write p #{00000000}
                enbase/flat take p 16"""))
                .isEqualTo("\"10F1E7E4D13B5915500FDD1FA32071C4\"");
    }

    @Test
    @DisplayName("DES and triple DES, in both modes")
    void desAndTripleDes() {
        String single = "#{0123456789ABCDEF}";
        String triple = "#{0123456789ABCDEF23456789ABCDEF01456789ABCDEF0123}";
        String now = "#{4E6F772069732074}";
        assertThat(runThrough("des_ecb", single, "none", now))
                .isEqualTo("\"3FA40E8A984D4815\"");
        assertThat(runThrough("des3_ecb", triple, "none", now))
                .isEqualTo("\"314F8327FA7A09A8\"");
        assertThat(runThrough("des_cbc", single, "#{1234567890ABCDEF}", now))
                .isEqualTo("\"E5C7CDDE872BF27C\"");
        assertThat(runThrough("des3_cbc", triple, "#{1234567890ABCDEF}", now))
                .isEqualTo("\"F3C0FF026C023089\"");
    }

    @Test
    @DisplayName("and DES holds back at eight bytes, not at sixteen")
    void desHoldsBackAtEightBytes() {
        assertThat(answerTo("""
                p: open make port! [scheme: 'crypt algorithm: 'des_ecb]
                modify p 'key #{0123456789ABCDEF}
                write p #{4E6F7720}
                first-read: read p
                reduce [first-read enbase/flat take p 16]"""))
                .isEqualTo("""
                        [_ "2E764270BE5A461A"]""");
    }

    @Test
    @DisplayName("ChaCha20 keeps nothing back once it has a block's worth")
    void chaCha20KeepsNothingBackOnceItHasABlock() {
        assertThat(answerTo("""
                c: open make port! [scheme: 'crypt algorithm: 'chacha20]
                modify c 'key #{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}
                modify c 'iv #{000000090000004A0000000000000001}
                write c #{000102030405060708090A0B0C0D0E0F1011121314}
                reduce [length? read c take c]"""))
                .isEqualTo("[21 _]");
    }
}
