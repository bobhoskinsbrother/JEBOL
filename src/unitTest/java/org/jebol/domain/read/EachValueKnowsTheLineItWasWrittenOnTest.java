package org.jebol.domain.read;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockStorage;
import org.jebol.domain.value.Construction;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.SourceOrigin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class EachValueKnowsTheLineItWasWrittenOnTest {

    private static final String FILE = "/app/main.reb";

    private static AnyBlockValue readFrom(int firstLine, String source) {
        return Transcoder.read(source, 1, Transcoder.Extent.WHOLE_SOURCE, Construction.refused(),
                Transcoder.Errors.STOP_READ, Optional.of(new SourceOrigin(FILE, firstLine))).asBlock();
    }

    private static AnyBlockValue read(String source) {
        return readFrom(1, source);
    }

    private static List<Integer> linesOf(AnyBlockValue block) {
        List<Integer> lines = new ArrayList<>();
        for (int at = 1; at <= block.storageLength(); at++) {
            lines.add(block.storage().lineAt(at));
        }
        return lines;
    }

    private static AnyBlockValue blockAt(AnyBlockValue outer, int position) {
        return (AnyBlockValue) outer.storage().at(position);
    }

    @Test
    @DisplayName("each value has the line it starts on, and the block its file")
    void valuesHaveTheirLines() {
        AnyBlockValue read = read("""
                a b

                c
                """);

        assertThat(linesOf(read)).containsExactly(1, 1, 3);
        assertThat(read.storage().sourceFile()).contains(FILE);
    }

    @Test
    @DisplayName("a block inside has lines of its own, and stands on the line of its bracket")
    void blocksInsideHaveTheirLines() {
        AnyBlockValue read = read("""
                either a [
                    b
                ][
                    c (
                        d
                    )
                ]
                """);

        assertThat(linesOf(read)).containsExactly(1, 1, 1, 3);
        assertThat(linesOf(blockAt(read, 3))).containsExactly(2);
        assertThat(linesOf(blockAt(read, 4))).containsExactly(4, 4);
        assertThat(linesOf(blockAt(blockAt(read, 4), 2))).containsExactly(5);
        assertThat(blockAt(blockAt(read, 4), 2).storage().sourceFile()).contains(FILE);
    }

    @Test
    @DisplayName("text and comments over several lines are counted")
    void textOverSeveralLinesIsCounted() {
        AnyBlockValue read = read("""
                a {one
                two
                three} b
                ; a comment
                c #{00
                01} d
                """);

        assertThat(linesOf(read)).containsExactly(1, 1, 3, 5, 5, 6);
    }

    @Test
    @DisplayName("a line may end with a carriage return and a line feed, or with either")
    void everyLineEndingIsCountedOnce() {
        assertThat(linesOf(read("a\r\nb\nc\rd"))).containsExactly(1, 2, 3, 4);
    }

    @Test
    @DisplayName("what is read from further down a file counts from there")
    void countsFromWhereItWasRead() {
        assertThat(linesOf(readFrom(12, """
                a
                b [
                    c
                ]"""))).containsExactly(12, 13, 13);
        assertThat(linesOf(blockAt(readFrom(12, """
                a
                b [
                    c
                ]"""), 3))).containsExactly(14);
    }

    @Test
    @DisplayName("nothing is kept when no file is named")
    void nothingIsKeptWithoutAFile() {
        AnyBlockValue read = Transcoder.transcode("a [b]").values().orElseThrow();

        assertThat(linesOf(read)).containsExactly(0, 0);
        assertThat(read.storage().sourceFile()).isEmpty();
        assertThat(blockAt(read, 2).storage().sourceFile()).isEmpty();
    }

    @Test
    @DisplayName("a copy keeps the lines, from the position it was copied from")
    void aCopyKeepsTheLines() {
        AnyBlockValue read = read("""
                a
                b
                [c
                d]""");

        AnyBlockValue copied = read.atIndex(2).copyAsCode();

        assertThat(linesOf(copied)).containsExactly(2, 3);
        assertThat(linesOf(blockAt(copied, 2))).containsExactly(3, 4);
        assertThat(copied.storage().sourceFile()).contains(FILE);
    }

    @Test
    @DisplayName("what is put into a block has no line, and what was there keeps its own as it moves")
    void whatIsPutInHasNoLine() {
        BlockStorage storage = read("""
                a
                b
                c
                d""").storage();

        storage.insertAt(1, IntegerValue.of(0));
        assertThat(lines(storage)).containsExactly(0, 1, 2, 3, 4);

        storage.spliceInAt(3, List.of(IntegerValue.of(1), IntegerValue.of(2)), null, 1);
        assertThat(lines(storage)).containsExactly(0, 1, 0, 0, 2, 3, 4);

        storage.removeAt(5);
        assertThat(lines(storage)).containsExactly(0, 1, 0, 0, 3, 4);

        storage.removeFrom(1, 2);
        assertThat(lines(storage)).containsExactly(0, 0, 3, 4);

        storage.moveItems(3, 1, 2);
        assertThat(lines(storage)).containsExactly(3, 4, 3, 4);

        storage.set(1, IntegerValue.of(9));
        storage.append(IntegerValue.of(9));
        assertThat(lines(storage)).containsExactly(0, 4, 3, 4, 0);
    }

    @Test
    @DisplayName("what is put at the end after some were removed has no line")
    void whatIsPutAtTheEndHasNoLine() {
        BlockStorage storage = read("""
                a
                b
                c""").storage();

        storage.removeFrom(2, 2);
        storage.append(IntegerValue.of(1));
        storage.append(IntegerValue.of(2));

        assertThat(lines(storage)).containsExactly(1, 0, 0);
    }

    private static List<Integer> lines(BlockStorage storage) {
        List<Integer> lines = new ArrayList<>();
        for (int at = 1; at <= storage.length(); at++) {
            lines.add(storage.lineAt(at));
        }
        return lines;
    }
}
