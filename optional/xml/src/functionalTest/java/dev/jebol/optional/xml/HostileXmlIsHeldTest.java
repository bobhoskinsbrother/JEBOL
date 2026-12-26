package dev.jebol.optional.xml;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HostileXmlIsHeldTest {

    private static String answerTo(String source) {
        String whole = "import 'xml " + source;
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(whole);
        return interpreter.display(interpreter.run(whole));
    }

    @Test
    @DisplayName("an entity a document declares is left as it is written, in content and in an attribute")
    void leavesDeclaredEntities() {
        assertThat(answerTo("""
                tree: decode 'xml {<!DOCTYPE a [<!ENTITY x "hey"><!ENTITY y "&x;&x;">]><a b="&y;">&y;</a>}
                tree/3""")).isEqualTo("""
                [["a" ["b" "&y;"] ["&y;"]]]""");
    }

    @Test
    @DisplayName("an entity that names a file reads nothing")
    void readsNoFile() {
        assertThat(answerTo("""
                tree: decode 'xml {<!DOCTYPE a [<!ENTITY x SYSTEM "file:///etc/passwd">]><a>&x;</a>}
                tree/3""")).isEqualTo("""
                [["a" _ ["&x;"]]]""");
    }

    @Test
    @DisplayName("a document type kept at an address is not fetched")
    void fetchesNothing() {
        assertThat(answerTo("""
                tree: decode 'xml {<!DOCTYPE a SYSTEM "http://127.0.0.1:1/x.dtd"><a>t</a>}
                reduce [tree/2/sysid tree/3]""")).isEqualTo("""
                ["http://127.0.0.1:1/x.dtd" [["a" _ ["t"]]]]""");
    }

    @Test
    @DisplayName("elements nested 200,000 deep are refused with an error a script can catch")
    void refusesDeepElements() {
        assertThat(answerTo("""
                failure: try [
                    decode 'xml append append/dup copy "" "<a>" 200000 append/dup copy "" "</a>" 200000
                ]
                reduce [failure/id 1 + 1]""")).isEqualTo("[stack-overflow 2]");
    }
}
