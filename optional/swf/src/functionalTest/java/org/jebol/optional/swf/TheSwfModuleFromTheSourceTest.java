package org.jebol.optional.swf;

import org.jebol.application.AnInterpreter;
import org.jebol.application.CarriedArchives;
import org.jebol.application.Interpreter;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TheSwfModuleFromTheSourceTest {

    private static final String QUIETLY = """
            import 'swf
            codecs/swf/verbose: 0
            """;

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String withMovie(String name, String source) {
        return "bin: " + CarriedArchives.asBinary(name) + "\n" + QUIETLY + source;
    }

    @Test
    @DisplayName("the fixtures are the files their names promise")
    void fixturesAreWhatTheySay() {
        assertThat(CarriedArchives.bytes("test1-deflate.swf")).hasSize(262).startsWith('C', 'W', 'S');
        assertThat(CarriedArchives.bytes("test2-lzma.swf")).hasSize(252).startsWith('Z', 'W', 'S');
    }

    @Test
    @DisplayName("the codec appears once the module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo("""
                before: none? find codecs 'swf
                import 'swf
                reduce [before object? codecs/swf]""")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("a zlib-compressed movie decodes: its version, all 25 frames and its 112 tags")
    void decodesCompressedWithZlib() {
        assertThat(answerTo(withMovie("test1-deflate.swf", """
                recognised: codecs/swf/identify bin
                movie: decode 'swf bin
                reduce [recognised movie/header/version movie/header/frames length? movie/tags]""")))
                .isEqualTo("[#(true) 37 25 112]");
    }

    @Test
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
            because = "it reads the movie with no LZMA, and the Android app carries LZMA beside this part")
    @DisplayName("an LZMA-compressed movie is an invalid argument naming lzma, as in R3 without LZMA")
    void refusesCompressedWithLzma() {
        assertThat(answerTo(withMovie("test2-lzma.swf", """
                raised: try [decode 'swf bin]
                reduce [raised/id raised/arg1]""")))
                .isEqualTo("[invalid-arg lzma]");
    }
}
