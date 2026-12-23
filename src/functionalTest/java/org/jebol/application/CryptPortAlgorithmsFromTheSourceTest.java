package org.jebol.application;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CryptPortAlgorithmsFromTheSourceTest {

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
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
            because = "it lists what the core has alone, and the Android app carries the Bulk ciphers beside it")
    @DisplayName("the catalogue names the ciphers of R3's Core product, and every one opens")
    void namesWhatThisBuildServesInTheCatalogue() {
        assertThat(answerTo("mold/flat system/catalog/ciphers")).isEqualTo("""
                {[aes-128-ecb aes-192-ecb aes-256-ecb aes-128-gcm aes-192-gcm aes-256-gcm]}""");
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
    @DisplayName("AES in electronic codebook, at all three key widths")
    void aesInElectronicCodebook() {
        assertThat(runThrough("AES-128-ECB", AES_128_KEY, "none", NIST_BLOCK))
                .isEqualTo("\"3AD77BB40D7A3660A89ECAF32466EF97\"");
        assertThat(runThrough("AES-192-ECB",
                "#{000102030405060708090A0B0C0D0E0F1011121314151617}",
                "none", COUNTING_BLOCK))
                .isEqualTo("\"DDA97CA4864CDFE06EAF70A0EC0D7191\"");
        assertThat(runThrough("AES-256-ECB",
                "#{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}",
                "none", COUNTING_BLOCK))
                .isEqualTo("\"8EA2B7CA516745BFEAFC49904B496089\"");
    }

    @Test
    @DisplayName("and decrypting gives the plain text back")
    void givesThePlainTextBackOnDecrypting() {
        assertThat(answerTo(String.format("""
                p: open make port! [
                    scheme: 'crypt algorithm: 'AES-128-ECB direction: 'decrypt
                ]
                modify p 'key %s
                write p #{3AD77BB40D7A3660A89ECAF32466EF97}
                read p""", AES_128_KEY))).isEqualTo(NIST_BLOCK);
    }

    @Test
    @DisplayName("a key shorter than the cipher wants is padded with noughts")
    void padsAShortKeyWithNoughts() {
        assertThat(runThrough("AES-128-ECB", "none", "none", NIST_BLOCK))
                .isEqualTo("\"CF2EA38A123BE20765EB8C5C56CAF224\"");
        assertThat(runThrough("AES-128-ECB", "#{2B}", "none", NIST_BLOCK))
                .isEqualTo("\"5FA1E453FAFD7C3CB3BE49F22A67BFD4\"");
        assertThat(runThrough("AES-128-ECB", "#{2B7E151628AED2A6ABF7158809CF4F}",
                "none", NIST_BLOCK))
                .isEqualTo("\"83CFB16C86A639C75795F4B4D58A2620\"");
    }

    @Test
    @DisplayName("and a key longer than it wants is truncated")
    void truncatesALongKey() {
        String exactly = runThrough("AES-128-ECB", AES_128_KEY, "none", NIST_BLOCK);
        assertThat(exactly).isEqualTo("\"3AD77BB40D7A3660A89ECAF32466EF97\"");
        assertThat(runThrough("AES-128-ECB",
                "#{2B7E151628AED2A6ABF7158809CF4F3CFF}", "none", NIST_BLOCK))
                .isEqualTo(exactly);
        assertThat(runThrough("AES-128-ECB",
                "#{2B7E151628AED2A6ABF7158809CF4F3CFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF}",
                "none", NIST_BLOCK)).isEqualTo(exactly);
    }

    @Test
    @DisplayName("GCM answers a cipher text and then its tag")
    void gcmAnswersACipherTextAndThenItsTag() {
        assertThat(gcmRun("encrypt", "#{1014F74310D1718D1CC8F65F033AAF83}",
                "#{6BB54C9FD83C12F5BA76CC83F7650D2C}", 16, "#{}", "#{}"))
                .isEqualTo("""
                        ["" "0B6B57DB309EFF920C8133B8691E0CAC"]""");
        assertThat(gcmRun("encrypt", "#{2397F163A0CB50B0E8C85F909B96ADC1}",
                "#{97A631F5F6FC928FFCE32EE2C92F5E50}", 15, "#{}", "#{}"))
                .isEqualTo("""
                        ["" "3B74CCA7BCDC07C8F8D4818DE714F2"]""");
    }

    @Test
    @DisplayName("a tag shorter than the JVM will issue is still answered")
    void stillAnswersATagShorterThanTheJvmWillIssue() {
        assertThat(gcmRun("encrypt", "#{239C15492D6DEEC979E79236BACA4635}",
                "#{916B8B5417578FA83D2E9E9B8E2E7F6B}", 4, "#{}", COUNTING_BLOCK))
                .isEqualTo("""
                        ["4398CD8F05AE2B6F05E3B70EBD035EB8" "AE1081D3"]""");
    }

    @Test
    @DisplayName("GCM takes data to authenticate but not to encrypt")
    void gcmTakesDataToAuthenticateButNotToEncrypt() {
        assertThat(gcmRun("encrypt", "#{C939CC13397C1D37DE6AE0E1CB7DB1F7}",
                "#{B3D8CC017CBB89B39E0F67E2}", 16,
                "#{24825602BD12A984E0092D3E448EDA5F}",
                "#{C3B3C41F113A31B73D9A5CD432103069}"))
                .isEqualTo("""
                        ["5B7D2C86BFB5BA192B5F3F96E6453930" "1EBD3FDE595B9B955B0BC93841930F44"]""");
    }

    @Test
    @DisplayName("decrypting answers the tag rather than checking it")
    void answersTheTagRatherThanCheckingItOnDecrypting() {
        assertThat(gcmRun("decrypt", "#{C939CC13397C1D37DE6AE0E1CB7DB1F7}",
                "#{B3D8CC017CBB89B39E0F67E2}", 16,
                "#{24825602BD12A984E0092D3E448EDA5F}",
                "#{93FE7D9E9BFD10348A5606E5CAFA7354}"))
                .isEqualTo("""
                        ["0B30950735729B9A9C9365A71EAF7A0D" "4F584D5960EEB2CB2C3708FD0BF0FF23"]""");
    }

    @Test
    @DisplayName("taking without reading first answers the cipher text and the tag")
    void answersBothOnTakingWithoutReadingFirst() {
        assertThat(gcmWritten(16, "#{0011223344556677}", "take p"))
                .isEqualTo("\"2275F76D886B5A143FB42E0F80037654306F3C0DB04288D4\"");
        assertThat(gcmWritten(0, "#{0011223344556677}", "take p"))
                .isEqualTo("\"2275F76D886B5A14\"");
    }

    @Test
    @DisplayName("a second write answers only the bytes the second write added")
    void answersOnlyASecondWritesOwnBytes() {
        assertThat(answerTo("""
                p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                modify p 'key #{000102030405060708090A0B0C0D0E0F}
                modify p 'iv  #{0F0E0D0C0B0A090807060504}
                modify p 'tag-length 16
                write p #{0011223344556677}
                first-half: enbase/flat read p 16
                write p #{8899AABBCCDDEEFF}
                reduce [first-half enbase/flat read p 16]"""))
                .isEqualTo("""
                        ["2275F76D886B5A14" "EDBE6C03CDD01C8B"]""");
    }

    @Test
    @DisplayName("and the two halves together are what one write answers")
    void answersTheSameInTwoHalvesAsInOneWrite() {
        assertThat(gcmWritten(16, "#{00112233445566778899AABBCCDDEEFF}", "read p"))
                .isEqualTo("\"2275F76D886B5A14EDBE6C03CDD01C8B\"");
    }

    @Test
    @DisplayName("an authenticated cipher with no vector answers nothing at all")
    void answersNothingForAnAuthenticatedCipherWithNoVector() {
        assertThat(answerTo(String.format("""
                p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                modify p 'key #{000102030405060708090A0B0C0D0E0F}
                write p %s
                read p""", COUNTING_BLOCK))).isEqualTo("_");
        assertThat(runThrough("AES-128-ECB",
                "#{000102030405060708090A0B0C0D0E0F}", "none", COUNTING_BLOCK))
                .isEqualTo("\"69C4E0D86A7B0430D8CDB78070B4C55A\"");
    }

    @Test
    @DisplayName("a tag length outside four to sixteen leaves nothing to take")
    void leavesNothingForATagLengthOutsideFourToSixteen() {
        assertThat(gcmTagOf(4)).isEqualTo("#{AF70D249}");
        for (int refused : new int[] {1, 3, 17, -1}) {
            assertThat(gcmTagOf(refused)).as("tag length " + refused).isEqualTo("_");
        }
    }

    @Test
    @DisplayName("asking for no tag leaves nothing to take, not an empty binary")
    void leavesNothingWhenAskedForNoTag() {
        assertThat(gcmTagOf(0)).isEqualTo("_");
    }

    private static String gcmTagOf(int tagLength) {
        return answerTo(String.format("""
                p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                modify p 'key #{000102030405060708090A0B0C0D0E0F}
                modify p 'iv  #{0F0E0D0C0B0A090807060504}
                modify p 'tag-length %d
                write p #{0011}
                read p
                take p""", tagLength));
    }

    @Test
    @DisplayName("a tag length between writes keeps both, a vector keeps only the second")
    void restartsTheCipherForAVectorButNotATagLength() {
        assertThat(gcmAcross("modify p 'tag-length 16")).isEqualTo("32");
        assertThat(gcmAcross("modify p 'iv  #{0F0E0D0C0B0A090807060504}"))
                .isEqualTo("16");
    }

    private static String gcmAcross(String between) {
        return answerTo(String.format("""
                p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                modify p 'key #{000102030405060708090A0B0C0D0E0F}
                modify p 'iv  #{0F0E0D0C0B0A090807060504}
                modify p 'tag-length 16
                write p %s
                %s
                write p %s
                length? read p""", COUNTING_BLOCK, between, COUNTING_BLOCK));
    }

    @Test
    @DisplayName("the bytes to authenticate come off one write, not several")
    void takesTheBytesToAuthenticateOffOneWrite() {
        assertThat(answerTo("""
                p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                modify p 'key #{000102030405060708090A0B0C0D0E0F}
                modify p 'iv  #{0F0E0D0C0B0A090807060504}
                modify p 'tag-length 16
                modify p 'aad-length 4
                write p #{AABB}
                write p #{CCDD0102030405060708}
                enbase/flat read p 16"""))
                .isEqualTo("\"2160D058CB36\"");
    }

    @Test
    @DisplayName("a cipher that would not start answers nothing to update and take too")
    void answersNothingToUpdateAndTakeForACipherThatWouldNotStart() {
        for (String asked : new String[] {"read p", "read update p", "take p"}) {
            assertThat(answerTo(String.format("""
                    p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                    modify p 'key #{000102030405060708090A0B0C0D0E0F}
                    write p %s
                    %s""", COUNTING_BLOCK, asked)))
                    .as(asked).isEqualTo("_");
        }
    }

    private static String gcmWritten(int tagLength, String data, String asked) {
        return answerTo(String.format("""
                p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                modify p 'key #{000102030405060708090A0B0C0D0E0F}
                modify p 'iv  #{0F0E0D0C0B0A090807060504}
                modify p 'tag-length %d
                write p %s
                enbase/flat %s 16""", tagLength, data, asked));
    }

    private static String gcmRun(String direction, String key, String vector,
            int tagLength, String toAuthenticate, String data) {

        return answerTo(String.format("""
                p: open make port! [scheme: 'crypt algorithm: 'AES-128-GCM]
                modify p 'direction '%s
                modify p 'key %s
                modify p 'iv %s
                modify p 'tag-length %d
                modify p 'aad-length length? %s
                write p %s
                write p %s
                reduce [enbase/flat read p 16 enbase/flat take p 16]""", direction, key, vector, tagLength, toAuthenticate, toAuthenticate, data));
    }
}
