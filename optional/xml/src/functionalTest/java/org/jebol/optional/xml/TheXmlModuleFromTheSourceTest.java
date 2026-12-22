package org.jebol.optional.xml;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TheXmlModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("importing it registers the codec, and imports the html-entities module it needs")
    void importBringsTheModuleItNeeds() {
        assertThat(answerTo("""
                before: reduce [none? find codecs 'xml none? find codecs 'html-entities]
                import 'xml
                append before reduce [object? codecs/xml object? codecs/html-entities]"""))
                .isEqualTo("[#(true) #(true) #(true) #(true)]");
    }

    @Test
    @DisplayName("a document decodes to its declaration, then each element's name, attributes and content, entities resolved")
    void decodesDocument() {
        assertThat(answerTo("""
                import 'xml
                [document #[] [["a" ["name" "Émily"] ["Émily ♠"]]]]
                    == decode 'xml {<a name="&#x00C9;mily">&#xC9;mily &spades;</a>}""")).isEqualTo("#(true)");
        assertThat(answerTo("""
                import 'xml
                tree: decode 'xml {<a name="x">b<c/>&amp;d</a>}
                ["a" ["name" "x"] ["b" ["c" #(none) #(none)] "&d"]] = tree/3/1""")).isEqualTo("#(true)");
    }
}
