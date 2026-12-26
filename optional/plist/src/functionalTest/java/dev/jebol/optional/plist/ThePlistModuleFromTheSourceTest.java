package dev.jebol.optional.plist;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ThePlistModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the codec appears once the module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo("""
                before: none? find codecs 'plist
                import 'plist
                reduce [before object? codecs/plist]""")).isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("a property list decodes to a map of its values, an entity in its text left as written")
    void decodesDictionary() {
        assertThat(answerTo("""
                import 'plist
                #[a: 5 b: #(true) c: ["x" "y &amp; z"]] = decode 'plist to binary! {<?xml version="1.0"?>\
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" \
                "http://www.apple.com/DTDs/PropertyList-1.0.dtd"><plist version="1.0"><dict>\
                <key>a</key><integer>5</integer><key>b</key><true/>\
                <key>c</key><array><string>x</string><string>y &amp; z</string></array></dict></plist>}"""))
                .isEqualTo("#(true)");
    }

    @Test
    @DisplayName("bytes that are no property list raise no-codec")
    void refusesOtherBytes() {
        assertThat(answerTo("""
                import 'plist
                raised: try [decode 'plist to binary! {not a plist}]
                reduce [raised/id raised/arg1]""")).isEqualTo("[no-codec plist]");
    }
}
