package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ADamagedGzipIsRefusedFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "{0} bytes before the end")
    @ValueSource(ints = {0, 3, 4, 7})
    @DisplayName("a byte changed in its checksum or its length is refused as damaged data")
    void refusesChangedTrailer(int back) {
        assertThat(answerTo("back: " + back + """

                z: compress "some text some text" 'gzip
                place: (length? z) - back
                z/:place: z/:place xor 1
                failure: try [decompress z 'gzip]
                reduce [failure/id failure/arg1]""")).isEqualTo("[bad-press 1]");
    }

    @Test
    @DisplayName("one that stops inside its checksum is refused")
    void refusesShortTrailer() {
        assertThat(answerTo("""
                z: compress "some text some text" 'gzip
                failure: try [decompress copy/part z (length? z) - 3 'gzip]
                failure/id""")).isEqualTo("bad-press");
    }

    @Test
    @DisplayName("bytes after a whole one are passed over")
    void passesOverWhatFollows() {
        assertThat(answerTo("""
                z: compress "some text some text" 'gzip
                "some text some text" = to string! decompress join z #{0102} 'gzip""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                z: compress "some text" 'gzip
                "some text" = to string! decompress join z z 'gzip""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the size asked for may be the whole size")
    void readsWholeSize() {
        assertThat(answerTo("""
                z: compress "some text" 'gzip
                9 = length? decompress/size z 'gzip 9""")).isEqualTo("#(true)");
    }
}
