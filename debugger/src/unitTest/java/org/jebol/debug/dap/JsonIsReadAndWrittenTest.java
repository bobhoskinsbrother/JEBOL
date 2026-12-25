package org.jebol.debug.dap;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonIsReadAndWrittenTest {

    private static Message read(String json) {
        return Message.read(json);
    }

    @Test
    @DisplayName("texts, numbers, flags, objects and lists are read by name")
    void readsByName() {
        Message message = read("""
                {"command": "evaluate", "seq": 12, "isOn": true, "isOff": false, "none": null,
                 "arguments": {"expression": "a: 1", "frameId": 3},
                 "breakpoints": [{"line": 4}, {"line": 7}],
                 "filters": ["every", "uncaught"], "empty": [], "nothing": {}}
                """);

        assertThat(message.text("command")).contains("evaluate");
        assertThat(message.number("seq")).hasValue(12);
        assertThat(message.isSet("isOn")).isTrue();
        assertThat(message.isSet("isOff")).isFalse();
        assertThat(message.isSet("absent")).isFalse();
        assertThat(message.text("none")).isEmpty();
        assertThat(message.part("arguments").text("expression")).contains("a: 1");
        assertThat(message.part("absent").text("expression")).isEmpty();
        assertThat(message.parts("breakpoints")).extracting(each -> each.number("line"))
                .containsExactly(OptionalInt.of(4), OptionalInt.of(7));
        assertThat(message.texts("filters")).containsExactly("every", "uncaught");
        assertThat(message.parts("empty")).isEmpty();
        assertThat(message.parts("absent")).isEmpty();
    }

    @Test
    @DisplayName("a value of another kind than the one asked for is not there")
    void anotherKindIsAbsent() {
        Message message = read("""
                {"line": "4", "name": 4, "list": {}, "part": [], "big": 1e300, "half": 1.5}""");

        assertThat(message.number("line")).isEmpty();
        assertThat(message.text("name")).isEmpty();
        assertThat(message.parts("list")).isEmpty();
        assertThat(message.part("part").text("x")).isEmpty();
        assertThat(message.number("big")).isEmpty();
        assertThat(message.number("half")).isEmpty();
    }

    @Test
    @DisplayName("every escape is read, and characters past ASCII with and without one")
    void escapesAreRead() {
        assertThat(read("""
                {"t": "a\\n\\t\\r\\b\\f\\/\\\\\\u00e9é\\ud83d\\ude00😀", "u": 1}""").text("t"))
                .contains("a\n\t\r\b\f/\\éé😀😀");
    }

    @Test
    @DisplayName("what is written is read back as it was")
    void whatIsWrittenIsReadBack() {
        String text = """
                quote " backslash \\ line,""" + "\nreturn\rtab\t bell\u0007 delete\u007f é 😀 \u2028.";
        Message written = Message.empty()
                .with("text", text)
                .with("number", -5)
                .with("yes", true)
                .with("part", Message.empty().with("in", "side"))
                .with("list", List.of(Message.empty().with("line", 1), Message.empty()))
                .with("words", List.of("one", "two"));

        Message back = read(written.write());

        assertThat(back.text("text")).isEqualTo(Optional.of(text));
        assertThat(back.number("number")).hasValue(-5);
        assertThat(back.isSet("yes")).isTrue();
        assertThat(back.part("part").text("in")).contains("side");
        assertThat(back.parts("list")).hasSize(2);
        assertThat(back.texts("words")).containsExactly("one", "two");
        assertThat(written.write()).doesNotContain("\n").doesNotContain("\u0007");
    }

    @ParameterizedTest
    @ValueSource(strings = {"12", "-7", "4102444800000", "1.5", "1.0E300"})
    @DisplayName("a number of any size is written as it was read")
    void numbersAreWrittenAsTheyWereRead(String number) {
        String json = """
                {"id":%s}""".replace("%s", number);

        assertThat(read(json).write()).isEqualTo(json);
    }

    @Test
    @DisplayName("half of a character is written as an escape, so the bytes are still UTF-8")
    void halfACharacterIsEscaped() {
        assertThat(Message.empty().with("t", "a\ud83db").write()).contains("\\ud83d");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "x", "[1]", "{", "{'a'}", "{'a':}", "{'a':1,}", "{'a':1} 2", "{'a':tru}",
        "{'a':'x}", "{'a':'\\x'}", "{'a':'\\u12'}", "{'a':[1 2]}", "{'a':--1}", "{a:1}"})
    @DisplayName("what is not a JSON object is refused")
    void whatIsNotAnObjectIsRefused(String withSingleQuotes) {
        String json = withSingleQuotes.replace('\'', '"');

        assertThatThrownBy(() -> read(json)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("nesting without end is refused rather than running out of stack")
    void nestingIsLimited() {
        String endless = """
                {"a":""" + "[".repeat(1_000_000);

        assertThatThrownBy(() -> read(endless)).isInstanceOf(IllegalArgumentException.class);
    }
}
