package org.jebol.domain.eval;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.TextFiles;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "it asks what the core lacks alone, and the Android app carries the optional parts beside it")
class ChecksumsAndBasesAreAbsentFromTheCoreFromTheSourceTest {

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String describeError(String source) {
        return answerTo(AnInterpreter.create(), "e: try [" + source + "] reduce [e/type e/id e/arg1]");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"md4", "ripemd160", "sha3-224", "sha3-256", "sha3-384", "sha3-512"})
    @DisplayName("CHECKSUM raises feature-na, with a key or without, even a key it would refuse")
    void refusesToSum(String method) {
        assertThat(describeError("checksum #{00} '" + method)).isEqualTo("[Internal feature-na _]");
        assertThat(describeError("checksum/with #{00} '" + method + " {key}")).isEqualTo("[Internal feature-na _]");
        assertThat(describeError("checksum/with #{00} '" + method + " 5")).isEqualTo("[Internal feature-na _]");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"md4", "ripemd160", "sha3-224", "sha3-256", "sha3-384", "sha3-512"})
    @DisplayName("a port on it raises invalid-spec, naming the method as it was written")
    void refusesToOpen(String method) {
        assertThat(describeError("open [scheme: 'checksum method: '" + method + "]"))
                .isEqualTo("[access invalid-spec " + method + "]");
        assertThat(describeError("open checksum:" + method))
                .isEqualTo("[access invalid-spec %" + method + "]");
    }

    @Test
    @DisplayName("a file is refused by the port FILE-CHECKSUM opens, once the refinements are checked")
    void refusesAFile(@TempDir Path directory) throws IOException {
        TextFiles.write(directory.resolve("subject.txt"), "The quick brown fox jumps over the lazy dog");
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(directory)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.FILES));

        assertThat(answerTo(interpreter,
                "e: try [checksum %subject.txt 'md4] equal? [access invalid-spec {md4}] reduce [e/type e/id e/arg1]"))
                .isEqualTo("#(true)");
        assertThat(answerTo(interpreter, "e: try [checksum/part %subject.txt 'md4 3] e/id"))
                .isEqualTo("bad-refines");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "enbase #{0102} 36", "enbase #{0102} 85", "enbase/flat #{0102} 85", "enbase #{} 36", "enbase 255 36",
            "enbase #{010203040506070809} 36",
            "debase {74} 36", "debase {!<} 85", "debase {} 85", "debase/url {!<} 85", "debase {!!} 36"})
    @DisplayName("ENBASE and DEBASE raise feature-na for base 36 and base 85, whatever they are given")
    void refusesTheTwoBases(String source) {
        assertThat(describeError(source)).isEqualTo("[Internal feature-na _]");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            enbase/part #{01} 36 0  | ""
            debase/part {!<} 85 0   | #{}
            """)
    @DisplayName("but none of the value encodes to nothing before the base is looked at")
    void answersNothingForNoneOfTheValue(String source, String expected) {
        assertThat(answerTo(AnInterpreter.create(), source)).isEqualTo(expected);
    }

    @Test
    @DisplayName("a base R3 never had is still an invalid argument, not a missing feature")
    void tellsAnUnknownBaseApart() {
        assertThat(describeError("enbase #{0102} 37")).isEqualTo("[Script invalid-arg 37]");
    }
}
