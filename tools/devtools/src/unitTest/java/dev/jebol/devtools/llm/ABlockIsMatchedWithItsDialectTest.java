package dev.jebol.devtools.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ABlockIsMatchedWithItsDialectTest {

    private static final MatchedBlock NESTED = new MatchedBlock("draw", """
            pen red
            push [
                translate 1x1
                wibble
            ]
            """);

    @Test
    @DisplayName("where it stopped is told with the line, also inside a block of its own")
    void tellsTheLineWhereItStopped() {
        assertThat(NESTED.describe("""
                match read draw 1 pen 255.0.0 _ _
                match read draw 3 push [translate 1x1 wibble]
                match read draw 4/1 translate 1x1
                match stop draw 4/3 wibble is no command here, and holds no value
                match takes draw 4/3 translate takes pair!
                _
                logic!""")).isEqualTo("""
                It stops at line 4: wibble is no command here, and holds no value.
                Before it, translate takes pair!, in any order.
                Nothing is painted from there on, and there is no error.

                Read before it:
                  line 1: pen 255.0.0
                  line 2: push [translate 1x1 wibble]
                  line 3: translate 1x1""");
    }

    @Test
    @DisplayName("a block that is read whole is told as it was read, and one written with its brackets is the same block")
    void tellsWhatWasRead() {
        assertThat(new MatchedBlock("text", """
                [
                    "a"
                    bold on
                ]""").describe("""
                match read text 1 type-spec "a"
                match read text 2 bold #(true)
                """)).isEqualTo("""
                text reads all of it:
                  line 2: "a"
                  line 3: bold #(true)""");
        assertThat(new MatchedBlock("draw", "").describe("")).isEqualTo("draw reads all of it: there is nothing in it.");
    }

    @Test
    @DisplayName("what is passed over is told first, as is a command of the other of draw and shape")
    void tellsWhatIsPassedOver() {
        assertThat(new MatchedBlock("draw", "hline 90 shape [box 1x1 wibble line 3x3]").describe("""
                match read draw 1 hline 90.0
                match read draw 3 shape [box 1x1 wibble line 3x3]
                match read shape 4/1 box 1x1 _ _
                match over shape 4/3 wibble is no command here, and holds no value
                match read shape 4/4 line 3x3
                """)).isEqualTo("""
                Passed over, with no error:
                  line 1: hline is not a command of draw
                  line 1: box is not a command of shape
                  line 1: wibble is no command here, and holds no value

                Read:
                  line 1: shape [box 1x1 wibble line 3x3]
                  line 1: line 3x3""");
    }

    @Test
    @DisplayName("code goes to the language as a string, so its quotes and braces stay what they are")
    void writesCodeAsAString() {
        assertThat(new MatchedBlock("text", """
                "a }" {b}
                """).writeCode()).contains("'text load/all ").contains("^}");
    }
}
