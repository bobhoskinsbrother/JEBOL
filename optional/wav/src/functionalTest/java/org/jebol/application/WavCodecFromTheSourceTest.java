package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.assertj.core.api.Assertions.assertThat;

class WavCodecFromTheSourceTest {

    private static final Path VENDORED =
            CarriedFixtures.directory("rebol-suite/units/files");

    private static Interpreter makeAnInterpreterReaching(Path directory) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(directory)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES));
        interpreter.run("import 'wav");
        return interpreter;
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readTheErrorIdFrom(Interpreter interpreter, String source) {
        return answerTo(interpreter,
                "e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    private static void layOut(Path directory) throws IOException {
        for (String name : new String[] {"drumloop.wav", "zblunk_02.wav"}) {
            Files.copy(VENDORED.resolve(name), directory.resolve(name),
                    StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Test
    @DisplayName("a WAV file loads as its declared format and its samples")
    void loadsAFileAsItsFormatAndItsSamples(@TempDir Path directory)
            throws IOException {

        layOut(directory);
        assertThat(answerTo(makeAnInterpreterReaching(directory), """
                sound: load %drumloop.wav
                reduce [
                    sound/type sound/rate sound/channels sound/bits
                    length? sound/data
                ]""")).isEqualTo("[wave 44100 1 16 42158]");
    }

    @Test
    @DisplayName("and its samples are these, whatever REBOL's own test asks for")
    void answersTheseSamplesWhateverTheSuiteAsksFor(@TempDir Path directory)
            throws IOException {

        layOut(directory);
        assertThat(answerTo(makeAnInterpreterReaching(directory), """
                sound: load %drumloop.wav
                reduce [
                    checksum to-binary sound/data 'crc24
                    copy/part sound/data 6
                    copy/part skip sound/data ((length? sound/data) - 4) 4
                ]"""))
                .isEqualTo("[14119576 #(int16! [256 0 0 0 0 0])"
                        + " #(int16! [-256 -256 -256 -256])]");
    }

    @Test
    @DisplayName("DECODE of the bytes answers the same as LOAD of the file")
    void decodesTheBytesAsLoadingTheFileDoes(@TempDir Path directory)
            throws IOException {

        layOut(directory);
        assertThat(answerTo(makeAnInterpreterReaching(directory), """
                sound: decode 'WAV read %zblunk_02.wav
                reduce [
                    sound/type sound/rate sound/channels sound/bits
                    length? sound/data
                    checksum to-binary sound/data 'crc24
                    copy/part sound/data 6
                ]"""))
                .isEqualTo("[wave 44100 1 16 26505 5445824"
                        + " #(int16! [-148 -3 -115 -320 -359 -176])]");
    }

    @Test
    @DisplayName("ENCODE writes a forty-four byte header and the samples after it")
    void encodeWritesAHeaderAndTheSamples(@TempDir Path directory) {
        assertThat(answerTo(makeAnInterpreterReaching(directory), """
                enbase/flat encode 'wav #(i16! [0 -1000 -2000 -1000 0 1000 2000 1000 0]) 16"""))
                .isEqualTo("""
                        {524946463600000057415645666D7420100000000100010044AC0000885801000200\
                        10006461746112000000000018FC30F818FC0000E803D007E8030000}""");
    }

    @Test
    @DisplayName("the codec appears once the module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo(AnInterpreter.create(), """
                before: none? find codecs 'wav
                import 'wav
                reduce [before object? codecs/wav]""")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("bytes laid out by hand decode to an object with the rate, channels and bits they state")
    void decodesBytesLaidOutByHand(@TempDir Path directory) {
        assertThat(answerTo(makeAnInterpreterReaching(directory), """
                b: binary #{}
                binary/write b [
                    #{52494646} UI32LE 36 #{57415645}
                    #{666D7420} UI32LE 16
                    UI16LE 1 UI16LE 1 UI32LE 8000 UI32LE 16000 UI16LE 2 UI16LE 16
                    #{64617461} UI32LE 4 #{01000200}
                ]
                snd: decode 'WAV b/buffer
                reduce [type? snd snd/rate snd/channels snd/bits]"""))
                .isEqualTo("[#(object!) 8000 1 16]");
    }

    @Test
    @DisplayName("and what it wrote decodes back to the samples it was given")
    void decodesBackWhatItWrote(@TempDir Path directory) {
        assertThat(answerTo(makeAnInterpreterReaching(directory), """
                samples: #(i16! [0 -1000 -2000 -1000 0 1000 2000 1000 0])
                sound: decode 'wav encode 'wav :samples
                reduce [
                    sound/type sound/rate sound/channels sound/bits
                    samples = sound/data
                ]""")).isEqualTo("[wave 44100 1 16 #(true)]");
    }

    @Test
    @DisplayName("decoding what is not a WAV runs off the end of the bytes")
    void runsOffTheEndDecodingWhatIsNotAWav(@TempDir Path directory) {
        Interpreter interpreter = makeAnInterpreterReaching(directory);
        assertThat(readTheErrorIdFrom(interpreter, "decode 'wav #{}"))
                .isEqualTo("out-of-range");
        assertThat(readTheErrorIdFrom(interpreter, "decode 'wav #{00010203}"))
                .isEqualTo("out-of-range");
        assertThat(readTheErrorIdFrom(interpreter, """
                decode 'wav to-binary {RIFF}""")).isEqualTo("out-of-range");
    }

    @Test
    @DisplayName("IDENTIFY says yes to a WAV and no to anything else")
    void identifySaysYesToAWavOnly(@TempDir Path directory) throws IOException {
        layOut(directory);
        assertThat(answerTo(makeAnInterpreterReaching(directory), """
                reduce [
                    codecs/wav/identify read %drumloop.wav
                    codecs/wav/identify #{00010203}
                    codecs/wav/identify #{}
                ]""")).isEqualTo("[#(true) #(false) #(false)]");
    }

    @Test
    @DisplayName("ENCODE refuses anything that is not a vector of samples")
    void encodeRefusesWhatIsNotAVector(@TempDir Path directory) {
        Interpreter interpreter = makeAnInterpreterReaching(directory);
        assertThat(readTheErrorIdFrom(interpreter, "encode 'wav [1 2 3]"))
                .isEqualTo("expect-arg");
        assertThat(readTheErrorIdFrom(interpreter, """
                encode 'wav {hello}""")).isEqualTo("expect-arg");
        assertThat(readTheErrorIdFrom(interpreter, "encode 'wav 5"))
                .isEqualTo("expect-arg");
    }
}
