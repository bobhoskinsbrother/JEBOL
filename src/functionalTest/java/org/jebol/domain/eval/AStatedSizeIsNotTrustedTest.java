package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AStatedSizeIsNotTrustedTest {

    private static final String SOUND_ZIP = """
            sound: encode 'zip [%a.txt [1-Jan-2020/10:20 "x"]]
            directory: index? find sound #{504B0102}
            """;

    private static String run(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String errorFrom(String source) {
        return run("e: try [" + source + "] either error? e [reduce [e/id e/arg1]]['read]");
    }

    @ParameterizedTest(name = "{0} is out of range at {1}")
    @CsvSource({
            "AT 99, 99",
            "AT 18, 18",
            "AT 0, 0",
            "AT -5, -5",
            "ATZ 17, 17",
            "ATZ -1, -1",
            "SKIP 99, 99",
            "SKIP 17, 17",
            "SKIP -3, -3",
            "PAD 32, 32",
    })
    @DisplayName("moving a reader outside its bytes names the place asked for")
    void refusesAPlaceOutsideTheBytes(String move, String named) {
        String start = move.startsWith("PAD") ? "UI8 " : "";

        assertThat(errorFrom("binary/read #{0300010203040506070809AABBCCDDEE} [" + start + move + " UI8]"))
                .isEqualTo("[out-of-range " + named + "]");
    }

    @Test
    @DisplayName("the tail itself is a place a reader can move to")
    void movesToTheTail() {
        assertThat(run("binary/read #{0102} [AT 3 a: BYTES]")).isEqualTo("[#{}]");
        assertThat(run("x: binary #{0102} binary/read x [SKIP 2] index? x/buffer")).isEqualTo("3");
    }

    @Test
    @DisplayName("fewer than no random bytes are refused, and none leave the buffer empty")
    void refusesFewerThanNoRandomBytes() {
        assertThat(errorFrom("binary/write 0 [RANDOM-BYTES -1]")).isEqualTo("[past-end _]");
        assertThat(run("x: binary 0 binary/write x [RANDOM-BYTES 0] length? x/buffer")).isEqualTo("0");
    }

    @Test
    @DisplayName("a writer moved before the first byte names the place asked for")
    void refusesAPlaceBeforeTheFirstByte() {
        assertThat(errorFrom("binary/write 4 [UI8 1 AT -1 UI8 1]")).isEqualTo("[out-of-range -1]");
        assertThat(errorFrom("binary/write 4 [UI8 1 ATZ -1 UI8 1]")).isEqualTo("[out-of-range -1]");
    }

    @Test
    @DisplayName("a place past thirty-two bits is refused by name, where R3 cuts it")
    void refusesAPlacePastThirtyTwoBits() {
        assertThat(errorFrom("binary/read #{030001} [AT 8589934593 UI8]"))
                .isEqualTo("[out-of-range 8589934593]");
        assertThat(errorFrom("binary/read #{030001} [SKIP 4294967296 UI8]"))
                .isEqualTo("[out-of-range 4294967296]");
    }

    @ParameterizedTest(name = "{0} after a length no input holds")
    @CsvSource({
            "UI32BYTES, 7FFFFFFF0102",
            "UI32BYTES, FFFFFFFF0102",
            "UI32LEBYTES, FFFFFF7F0102",
            "UI32LEBYTES, FCFFFF7F0102",
    })
    @DisplayName("a run of bytes longer than what is left is refused")
    void refusesARunLongerThanTheRest(String code, String bytes) {
        assertThat(errorFrom("binary/read #{" + bytes + "} [" + code + "]")).startsWith("[out-of-range ");
    }

    @ParameterizedTest(name = "{0} of {1}")
    @CsvSource({
            "MSDOS-DATE, 0000",
            "MSDOS-DATE, FFFF",
            "MSDOS-DATE, 2050",
            "MSDOS-DATE, 5E50",
            "MSDOS-DATETIME, 00000000",
            "MSDOS-DATETIME, FFFFFFFF",
    })
    @DisplayName("an MSDOS day no calendar has is none")
    void readsAnImpossibleDayAsNone(String code, String bytes) {
        assertThat(run("binary/read #{" + bytes + "} '" + code)).isEqualTo("_");
    }

    @Test
    @DisplayName("a zip that gives no day for its file is still read")
    void readsAZipWithNoDay() {
        assertThat(run(SOUND_ZIP + """
                damaged: head change at copy sound 11 #{00000000}
                damaged: head change at damaged directory + 12 #{00000000}
                second decode 'zip damaged""")).isEqualTo("[_ #{78} -1931733373]");
    }

    @Test
    @DisplayName("a sound file whose checksum has its top bit set is not reported as damaged")
    void acceptsAChecksumWithItsTopBitSet() {
        assertThat(run(SOUND_ZIP + """
                reported: 0
                lib/log-error: func [id message][reported: reported + 1]
                decode 'zip sound
                reported""")).isEqualTo("0");
    }

    @Test
    @DisplayName("a file whose checksum is wrong is reported once")
    void reportsAWrongChecksum() {
        assertThat(run(SOUND_ZIP + """
                reported: 0
                lib/log-error: func [id message][reported: reported + 1]
                damaged: head change at copy sound directory + 16 #{00000000}
                decode 'zip damaged
                reported""")).isEqualTo("1");
    }

    @Test
    @DisplayName("an image of more bytes than any memory here holds is refused as too big")
    void refusesAnImageTooBigToHold() {
        assertThat(errorFrom("make image! 65535x65535")).isEqualTo("[no-memory _]");
        assertThat(errorFrom("make image! 32768x32768")).isEqualTo("[no-memory _]");
        assertThat(errorFrom("make image! 65536x1")).isEqualTo("[size-limit #(image!)]");
    }
}
