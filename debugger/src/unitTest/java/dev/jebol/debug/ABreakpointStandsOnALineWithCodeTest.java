package dev.jebol.debug;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ABreakpointStandsOnALineWithCodeTest {

    @Test
    @DisplayName("a line with code keeps its breakpoint, and any other hands it to the next that has some")
    void movesToTheNextLineWithCode() {
        CodeLines lines = CodeLines.readFrom("""
                REBOL [
                    title: "main"
                ]

                ; what it starts with
                a: 1
                b: {two
                lines}
                if a = 1 [

                    print b
                ]
                """);

        assertThat(lines.findFrom(6)).hasValue(6);
        assertThat(lines.findFrom(7)).hasValue(7);
        assertThat(lines.findFrom(8)).hasValue(9);
        assertThat(lines.findFrom(10)).hasValue(11);
        assertThat(lines.findFrom(12)).isEmpty();
    }

    @Test
    @DisplayName("the header and what stands above it are not code")
    void theHeaderIsNotCode() {
        CodeLines lines = CodeLines.readFrom("""
                #!/usr/bin/env jebol
                it's a script
                Rebol [
                    title: "main"
                ]
                a: 1
                """);

        assertThat(lines.findFrom(1)).hasValue(6);
        assertThat(lines.findFrom(4)).hasValue(6);
    }

    @Test
    @DisplayName("a script inside brackets has the lines between them")
    void aScriptInsideBracketsHasItsLines() {
        CodeLines lines = CodeLines.readFrom("""
                notes
                [REBOL [title: "main"]
                a: 1

                b: 2
                ]
                """);

        assertThat(lines.findFrom(1)).hasValue(3);
        assertThat(lines.findFrom(4)).hasValue(5);
        assertThat(lines.findFrom(6)).isEmpty();
    }

    @Test
    @DisplayName("a value written as it is made is read without being made")
    void nothingIsMade() {
        CodeLines lines = CodeLines.readFrom("REBOL []\na: #(object! [b: 1])\nc: #(true)\n\nd: 1\n");

        assertThat(lines.findFrom(2)).hasValue(2);
        assertThat(lines.findFrom(4)).hasValue(5);
    }

    @Test
    @DisplayName("a file without a header is code from its first line")
    void aFileWithoutAHeaderIsAllCode() {
        CodeLines lines = CodeLines.readFrom("a: 1\n\nb: 2\n");

        assertThat(lines.findFrom(1)).hasValue(1);
        assertThat(lines.findFrom(2)).hasValue(3);
    }

    @Test
    @DisplayName("in a file that cannot be read a breakpoint stays on the line it was put on")
    void anUnreadableFileKeepsItsBreakpoints() {
        CodeLines lines = CodeLines.readFrom("REBOL []\n\na: 1\nb: [\n");

        assertThat(lines.findFrom(2)).hasValue(2);
        assertThat(lines.findFrom(9)).hasValue(9);
    }
}
