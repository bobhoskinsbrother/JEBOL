package org.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class AModuleInAnAbsentOptionalPartFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    static Stream<String> modulesInOptionalParts() {
        return Stream.of("mysql", "csv", "xml", "html-entities", "wav", "ico", "plist", "bbcode", "swf", "pdf",
                "daytime", "prebol");
    }

    @ParameterizedTest
    @MethodSource("modulesInOptionalParts")
    @DisplayName("the module table does not offer it, as it offers nothing this build cannot serve")
    void tableDoesNotOfferIt(String name) {
        assertThat(answerTo("find words-of system/modules '" + name)).isEqualTo("_");
    }

    @ParameterizedTest
    @MethodSource("modulesInOptionalParts")
    @DisplayName("importing it raises cannot-open, saying the module was not found, and fetches nothing")
    void importIsRefused(String name) {
        assertThat(answerTo("e: try [import '" + name + "] reduce [e/id e/arg1 e/arg2]"))
                .isEqualTo(String.format("""
                        [cannot-open %s "module not found"]""", name));
    }

    @ParameterizedTest
    @CsvSource({"mysql, mysql://me:secret@127.0.0.1/db", "daytime, daytime://127.0.0.1", "whois, whois://127.0.0.1"})
    @DisplayName("opening its scheme raises no-scheme, as R3's Core product does")
    void schemeIsUnknown(String name, String address) {
        assertThat(answerTo("e: try [open " + address + "] reduce [e/id e/arg1]"))
                .isEqualTo("[no-scheme " + name + "]");
    }

    @Test
    @DisplayName("a colour's name has no value, as in R3's Core product")
    void colourHasNoValue() {
        assertThat(answerTo("e: try [red] reduce [e/id e/arg1]")).isEqualTo("[no-value red]");
    }

    @Test
    @DisplayName("decoding with its codec raises no-codec, as R3 does before the import")
    void codecIsUnknown() {
        assertThat(answerTo("e: try [decode 'csv to binary! {a,b}] reduce [e/id e/arg1]")).isEqualTo("[no-codec csv]");
    }
}
