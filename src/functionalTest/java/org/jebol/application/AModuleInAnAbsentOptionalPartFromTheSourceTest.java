package org.jebol.application;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.DESKTOP_WINDOWS},
        because = "it asks what the core lacks alone, and the Android app carries the optional parts beside it")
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

    @ParameterizedTest
    @ValueSource(strings = {"red", "form-oid", "filter", "unfilter", "hsv-to-rgb", "rgb-to-hsv", "color-distance",
            "image-diff", "tint", "luminosity", "grayscale", "resize", "premultiply", "blur"})
    @DisplayName("a word an optional part defines has no value, as in R3's Core product")
    void wordHasNoValue(String word) {
        assertThat(answerTo("e: try [" + word + "] reduce [e/id e/arg1]")).isEqualTo("[no-value " + word + "]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"form-oid", "filter", "unfilter", "hsv-to-rgb", "rgb-to-hsv", "color-distance",
            "image-diff", "tint", "luminosity", "grayscale", "resize", "premultiply", "blur"})
    @DisplayName("nor does the catalogue of natives list one")
    void catalogueLeavesItOut(String word) {
        assertThat(answerTo("find system/catalog/natives '" + word)).isEqualTo("_");
    }

    @Test
    @DisplayName("the DER codec writes an object identifier with its own function instead")
    void derCodecFormsObjectIdentifiers() {
        assertThat(answerTo("equal? codecs/der/form-oid #{2A864886F70D} {1.2.840.113549}")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("decoding with its codec raises no-codec, as R3 does before the import")
    void codecIsUnknown() {
        assertThat(answerTo("e: try [decode 'csv to binary! {a,b}] reduce [e/id e/arg1]")).isEqualTo("[no-codec csv]");
    }
}
