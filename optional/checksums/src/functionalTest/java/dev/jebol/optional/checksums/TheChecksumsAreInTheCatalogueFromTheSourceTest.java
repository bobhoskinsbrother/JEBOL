package dev.jebol.optional.checksums;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.TextFiles;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheChecksumsAreInTheCatalogueFromTheSourceTest {

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String answerTo(String source) {
        return answerTo(AnInterpreter.create(), source);
    }

    @Test
    @DisplayName("the catalogue names all twenty methods in Rebol's order")
    void namesEveryMethodInRebolsOrder() {
        assertThat(answerTo("""
                system/catalog/checksums = [
                    adler32 crc24 crc32
                    md4 md5 ripemd160
                    sha1 sha224 sha256 sha384 sha512
                    sha3-224 sha3-256 sha3-384 sha3-512
                    xxh3 xxh32 xxh64 xxh128
                    tcp
                ]""")).isEqualTo("#(true)");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "md4,       1BEE69A46BA811185C194762ABAEAE90",
            "ripemd160, 37F332F68DB77BD9D7EDD4969571AD671CF9DD3B",
            "sha3-224,  D15DADCEAA4D5D7BB3B48F446421D542E08AD8887305E28D58335795",
            "sha3-256,  69070DDA01975C8C120C3AADA1B282394E7F032FA9CF32F4CB2259A0897DFC04",
            "sha3-384,  7063465E08A93BCE31CD89D2E3CA8F602498696E253592ED26F07BF7E703CF328"
                    + "581E1471A7BA7AB119B1A9EBDF8BE41",
            "sha3-512,  01DEDD5DE4EF14642445BA5F5B97C15E47B9AD931326E4B0727CD94CEFC44FFF2"
                    + "3F07BF543139939B49128CAF436DC1BDEE54FCB24023A08D9403F9B4BF0D450",
    })
    @DisplayName("CHECKSUM reads a file with each of them")
    void readsAFile(String method, String expected, @TempDir Path directory) throws IOException {
        TextFiles.write(directory.resolve("subject.txt"), "The quick brown fox jumps over the lazy dog");
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(directory)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES));

        assertThat(answerTo(interpreter, "#{" + expected + "} = checksum %subject.txt '" + method))
                .isEqualTo("#(true)");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"md4", "ripemd160", "sha3-224", "sha3-256", "sha3-384", "sha3-512"})
    @DisplayName("a port sums what is written in pieces, across every block boundary, as one call does")
    void sumsPiecesAsOneCallDoes(String method) {
        assertThat(answerTo("""
                whole: copy #{}
                p: open checksum:METHOD
                right: true
                repeat i 160 [
                    piece: append/dup copy #{} i // 256 i
                    append whole piece
                    write p piece
                    unless (read p) = checksum whole 'METHOD [right: false]
                ]
                reduce [right length? whole p/spec/method]""".replace("METHOD", method)))
                .isEqualTo("[#(true) 12880 " + method + "]");
    }
}
