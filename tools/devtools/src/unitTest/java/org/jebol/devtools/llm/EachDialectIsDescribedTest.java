package org.jebol.devtools.llm;

import org.jebol.devtools.llm.DialectNotes.Command;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EachDialectIsDescribedTest {

    @Test
    @DisplayName("a command is described with the types it takes, what it does and an example")
    void describesACommand() {
        assertThat(DialectNotes.read("draw").describeCommand("box", Map.of("box", "pair! pair! decimal!")))
                .startsWith("box: pair! pair! decimal!").contains("corner to corner", "e.g. box 10x10 90x40 5");
        assertThat(DialectNotes.read("text").describeCommand("nl", Map.of("newline", "")))
                .startsWith("newline, nl: takes nothing");
    }

    @Test
    @DisplayName("a command it does not have is refused with the ones it has")
    void refusesAnUnknownCommand() {
        assertThatThrownBy(() -> DialectNotes.read("shape").describeCommand("box", Map.of()))
                .isInstanceOf(ToolFailed.class).hasMessageContaining("box").hasMessageContaining("hline");
    }

    @Test
    @DisplayName("the types are read from the lines that say them, and from no others")
    void readsTypes() {
        assertThat(DialectNotes.readTypes("box [pair! pair!]\nclose []\nclosed _\n== none"))
                .isEqualTo(Map.of("box", "pair! pair!", "close", ""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"draw", "shape", "text", "effect"})
    @DisplayName("each description is a whole sentence, each example uses its command, and no command is there twice")
    void describesEachInFull(String dialect) {
        DialectNotes notes = DialectNotes.read(dialect);
        List<String> names = notes.commands().stream().flatMap(command -> command.names().stream()).toList();

        assertThat(notes.introduction()).endsWith(".");
        assertThat(names).doesNotHaveDuplicates();
        assertThat(notes.commands()).extracting(command -> command.names().getFirst()).isSorted();
        assertThat(notes.commands()).allSatisfy(EachDialectIsDescribedTest::assertIsWhole);
    }

    private static void assertIsWhole(Command command) {
        assertThat(command.description()).endsWith(".");
        assertThat(command.names()).contains(command.example().split(" ")[0]);
    }
}
