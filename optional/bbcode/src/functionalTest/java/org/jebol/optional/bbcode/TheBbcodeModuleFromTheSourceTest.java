package org.jebol.optional.bbcode;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TheBbcodeModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("the codec appears once the module is imported")
    void codecWaitsForImport() {
        assertThat(answerTo("""
                before: none? find codecs 'bbcode
                import 'bbcode
                reduce [before object? codecs/bbcode]""")).isEqualTo("[#(true) #(true)]");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            text [b]bold [i]italic[/b] | <p>text <b>bold <i>italic</i></b></p>
            [url=http://example]Test[/url] <script> | <p><a href="http://example">Test &lt;script></a></p>
            [img]a.png[/img] | <p><img src="a.png" alt=""></p>
            """)
    @DisplayName("BBcode decodes to HTML as R3 writes it, a tag of the text's own escaped")
    void decodesToHtml(String bbcode, String html) {
        assertThat(answerTo(String.format("import 'bbcode {%s} == decode 'bbcode {%s}", html, bbcode)))
                .isEqualTo("#(true)");
    }
}
