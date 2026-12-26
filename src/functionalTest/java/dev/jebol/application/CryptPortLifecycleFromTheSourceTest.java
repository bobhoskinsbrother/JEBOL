package dev.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;


class CryptPortLifecycleFromTheSourceTest {

    private static final String KEY = "#{2B7E151628AED2A6ABF7158809CF4F3C}";

    private static final String VECTOR = "#{000102030405060708090A0B0C0D0E0F}";

    private static final String BLOCK = "#{6BC1BEE22E409F96E93D7E117393172A}";

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readTheErrorIdFrom(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    private static String readTheErrorArgumentFrom(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/arg1] ['no-error]");
    }

    private static String openOn(String algorithm) {
        return "p: open make port! [scheme: 'crypt algorithm: '" + algorithm + "]\n";
    }

    @Test
    @DisplayName("an algorithm is required, and it must be one this build serves")
    void requiresAnAlgorithm() {
        assertThat(readTheErrorIdFrom("open make port! [scheme: 'crypt]"))
                .isEqualTo("invalid-spec");
        assertThat(readTheErrorIdFrom("""
                open make port! [scheme: 'crypt algorithm: 'NONSENSE-1]"""))
                .isEqualTo("invalid-spec");
        assertThat(readTheErrorArgumentFrom("""
                open make port! [scheme: 'crypt algorithm: 'NONSENSE-1]"""))
                .isEqualTo("NONSENSE-1");
    }

    @Test
    @DisplayName("the url form names the algorithm, and its fragment the direction")
    void namesTheAlgorithmAndTheDirectionInTheUrlForm() {
        assertThat(answerTo("""
                p: open crypt://AES-128-GCM#decrypt
                reduce [p/spec/algorithm p/spec/direction]"""))
                .isEqualTo("[AES-128-GCM decrypt]");
        assertThat(answerTo("""
                p: open crypt://AES-128-GCM
                p/spec/direction""")).isEqualTo("encrypt");
    }

    @Test
    @DisplayName("a direction that is neither encrypting nor decrypting is refused")
    void refusesADirectionThatIsNeither() {
        assertThat(readTheErrorIdFrom("open crypt://AES-128-GCM#sideways"))
                .isEqualTo("invalid-spec");
        assertThat(readTheErrorArgumentFrom("open crypt://AES-128-GCM#sideways"))
                .isEqualTo("\"sideways\"");
    }

    @Test
    @DisplayName("the key and the vector do not stay in the specification")
    void keepsTheKeyAndTheVectorOutOfTheSpecification() {
        assertThat(answerTo(String.format("""
                p: open make port! [
                    scheme: 'crypt algorithm: 'AES-128-GCM
                    key: %s init-vector: %s
                ]
                reduce [p/spec/key p/spec/init-vector p/spec/ref]""", KEY, VECTOR)))
                .isEqualTo("[_ _ crypt://AES-128-GCM#encrypt]");
    }

    @Test
    @DisplayName("and the port still has them, so the key went somewhere")
    void keepsTheKeySomewhere() {
        assertThat(answerTo(String.format("""
                p: open make port! [
                    scheme: 'crypt algorithm: 'AES-128-GCM
                    key: %s init-vector: %s
                ]
                write p %s
                enbase/flat read p 16""", KEY, VECTOR, BLOCK)))
                .isEqualTo("\"26DC8371A5FF7B697D604F8B955E733B\"");
    }

    @Test
    @DisplayName("opening checks the algorithm, not only making the port")
    void checksTheAlgorithmAgainOnOpening() {
        assertThat(readTheErrorIdFrom(openOn("AES-128-ECB") + """
                close p
                p/spec/algorithm: 'NONSENSE-1
                open p
                write p #{00112233445566778899AABBCCDDEEFF}
                read p""")).isEqualTo("invalid-spec");
    }

    @Test
    @DisplayName("opening a port that is already open is refused")
    void refusesOpeningAnOpenPort() {
        assertThat(readTheErrorIdFrom(openOn("AES-128-GCM") + "open p"))
                .isEqualTo("already-open");
        assertThat(readTheErrorArgumentFrom(openOn("AES-128-GCM") + "open p"))
                .isEqualTo("crypt://AES-128-GCM#encrypt");
    }

    @Test
    @DisplayName("every action on a closed port is refused, and names the port")
    void refusesEveryActionOnAClosedPort() {
        for (String action : new String[] {
                "write p #{00}", "read p", "update p", "take p",
                "modify p 'key " + KEY, "close p"}) {
            assertThat(readTheErrorIdFrom(openOn("AES-128-GCM") + "close p\n" + action))
                    .as(action).isEqualTo("not-open");
        }
        assertThat(readTheErrorArgumentFrom(openOn("AES-128-GCM") + "close p\nread p"))
                .isEqualTo("crypt://AES-128-GCM#encrypt");
    }

    @Test
    @DisplayName("asking whether a closed port is open raises rather than answering")
    void raisesOnAskingWhetherAClosedPortIsOpen() {
        assertThat(answerTo(openOn("AES-128-GCM") + "open? p")).isEqualTo("#(true)");
        assertThat(readTheErrorIdFrom(openOn("AES-128-GCM") + "close p\nopen? p"))
                .isEqualTo("not-open");
    }

    @Test
    @DisplayName("only bytes can be written to it")
    void writesOnlyBytes() {
        for (String data : new String[] {"{hello}", "5", "none", "[1 2 3]", "1.5"}) {
            assertThat(readTheErrorIdFrom(openOn("AES-128-GCM") + "write p " + data))
                    .as(data).isEqualTo("feature-na");
        }
        assertThat(readTheErrorArgumentFrom(openOn("AES-128-GCM") + "write p 5"))
                .isEqualTo("crypt://AES-128-GCM#encrypt");
    }

    @Test
    @DisplayName("a field that is not a word changes nothing and is not refused")
    void changesNothingForAFieldThatIsNotAWord() {
        assertThat(answerTo(openOn("AES-128-GCM") + "port? modify p none 1"))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a field the port has not got is refused, and named")
    void refusesAFieldThePortHasNotGot() {
        assertThat(readTheErrorIdFrom(openOn("AES-128-GCM") + "modify p 'nonsense 1"))
                .isEqualTo("invalid-arg");
        assertThat(readTheErrorArgumentFrom(openOn("AES-128-GCM") + "modify p 'nonsense 1"))
                .isEqualTo("nonsense");
    }

    @Test
    @DisplayName("a value a field cannot hold answers false")
    void answersFalseForAValueAFieldCannotHold() {
        assertThat(answerTo(openOn("AES-128-GCM") + "modify p 'direction 'sideways"))
                .isEqualTo("#(false)");
        assertThat(answerTo(openOn("AES-128-GCM") + "modify p 'algorithm 'NOPE"))
                .isEqualTo("#(false)");
        assertThat(answerTo(openOn("AES-128-GCM") + """
                modify p 'init-vector {abc}""")).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("a key may be text where a vector may not")
    void takesTextForAKeyButNotForAVector() {
        assertThat(answerTo(openOn("AES-128-ECB") + String.format("""
                modify p 'key {abcdefghijklmnop}
                write p %s
                enbase/flat read p 16""", BLOCK)))
                .isEqualTo("\"69E36F18733C673656624D6D8F18389B\"");
    }

    @Test
    @DisplayName("IV is the other spelling of INIT-VECTOR")
    void ivIsTheOtherSpellingOfInitVector() {
        assertThat(answerTo(openOn("AES-128-GCM") + String.format("""
                modify p 'key %s
                modify p 'iv %s
                write p %s
                enbase/flat read p 16""", KEY, VECTOR, BLOCK)))
                .isEqualTo("\"26DC8371A5FF7B697D604F8B955E733B\"");
    }

    @Test
    @DisplayName("the algorithm can be changed on an open port")
    void changesTheAlgorithmOnAnOpenPort() {
        assertThat(answerTo(openOn("AES-128-ECB") + String.format("""
                modify p 'key %s
                write p %s
                first-answer: enbase/flat read p 16
                modify p 'algorithm 'AES-256-ECB
                modify p 'key #{000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F}
                write p #{00112233445566778899AABBCCDDEEFF}
                reduce [first-answer enbase/flat read p 16]""", KEY, BLOCK)))
                .isEqualTo("""
                        ["3AD77BB40D7A3660A89ECAF32466EF97" "8EA2B7CA516745BFEAFC49904B496089"]""");
    }
}
