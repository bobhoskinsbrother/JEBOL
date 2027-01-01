package dev.jebol.adapter.web;

import dev.jebol.domain.host.PasswordInput;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TypingMessageTest {

    @Test
    @DisplayName("a form taking the typing tells the page so, with the heading the hidden input is named by")
    void writesHeldWithItsHeading() {
        assertThat(TypingMessage.takeTyping("Your name?").write()).isEqualTo("""
                {"type":"typing","held":true,"heading":"Your name?"}""");
    }

    @Test
    @DisplayName("a form letting the typing go says so with an empty heading")
    void writesReleased() {
        assertThat(TypingMessage.releaseTyping().write()).isEqualTo("""
                {"type":"typing","held":false,"heading":""}""");
    }

    @Test
    @DisplayName("a heading with quotes, a backslash or a line end cannot break the message")
    void escapesTheHeading() {
        assertThat(TypingMessage.takeTyping("""
                say "x"\\
                """).write()).isEqualTo("""
                {"type":"typing","held":true,"heading":"say \\"x\\"\\\\\\n"}""");
    }

    @Test
    @DisplayName("a field that hides its text says where it is and whether it holds any")
    void writesWhereAPasswordIsTyped() {
        assertThat(TypingMessage.takePassword(new PasswordInput(4, -3, 300, 56, true)).write()).isEqualTo("""
                {"type":"typing","held":true,"heading":"Password",\
                "password":{"left":4,"top":-3,"wide":300,"high":56,"holdsText":true}}""");
    }

    @Test
    @DisplayName("a password's place that changed is said alone, so that nothing is asked to take the typing again")
    void writesWhereAPasswordMoved() {
        assertThat(TypingMessage.movePassword(new PasswordInput(4, 9, 300, 56, false)).write()).isEqualTo("""
                {"type":"typing","moved":true,"password":{"left":4,"top":9,"wide":300,"high":56,"holdsText":false}}""");
    }
}
