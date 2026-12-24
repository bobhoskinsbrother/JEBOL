package org.jebol.debug.dap;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MessagesAreFramedByTheirLengthTest {

    private static String framed(String body) {
        return "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + body;
    }

    private static MessageStream reading(String arrived) {
        return new MessageStream(new ByteArrayInputStream(arrived.getBytes(StandardCharsets.UTF_8)),
                OutputStream.nullOutputStream());
    }

    @Test
    @DisplayName("messages are read one after another until there are no more")
    void messagesAreRead() throws IOException {
        MessageStream stream = reading(framed("""
                {"command":"é"}""") + framed("""
                {"command":"two"}"""));

        assertThat(stream.read().orElseThrow().text("command")).contains("é");
        assertThat(stream.read().orElseThrow().text("command")).contains("two");
        assertThat(stream.read()).isEmpty();
    }

    @Test
    @DisplayName("a length is read in any case, beside a content type")
    void headersAreReadInAnyCase() throws IOException {
        assertThat(reading("""
                content-length: 2\r
                Content-Type: application/vscode-jsonrpc; charset=utf-8\r
                \r
                {}""").read()).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "POST / HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 2\r\n\r\n{}",
        "Content-Length: 2\r\nOrigin: https://a.test\r\n\r\n{}",
        "GET / HTTP/1.1\r\n\r\n",
        "\r\n\r\n",
        "Content-Length: -1\r\n\r\n{}",
        "Content-Length: many\r\n\r\n{}",
        "Content-Length: 99999999999\r\n\r\n{}",
        "Content-Type: x\r\n\r\n{}",
        "{}"})
    @DisplayName("anything but a length and a content type before a message is refused, as a web page's request is")
    void otherHeadersAreRefused(String arrived) {
        assertThatThrownBy(() -> reading(arrived).read()).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("a line that never ends is refused before it fills the memory")
    void anEndlessLineIsRefused() {
        assertThatThrownBy(() -> reading("x".repeat(100_000)).read()).isInstanceOf(IOException.class)
                .hasMessageContaining("too long");
    }

    @Test
    @DisplayName("a message cut short is refused")
    void aMessageCutShortIsRefused() {
        assertThatThrownBy(() -> reading("Content-Length: 10\r\n\r\n{}").read()).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> reading("Content-Length: 10\r\n").read()).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("what is sent is numbered and headed by its length in bytes")
    void whatIsSentIsNumbered() throws IOException {
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        MessageStream stream = new MessageStream(new ByteArrayInputStream(new byte[0]), sent);

        stream.send(Message.empty().with("event", "é"));
        stream.send(Message.empty().with("event", "two"));

        MessageStream back = reading(sent.toString(StandardCharsets.UTF_8));
        Message first = back.read().orElseThrow();
        assertThat(first.text("event")).contains("é");
        assertThat(first.number("seq")).hasValue(1);
        assertThat(back.read().orElseThrow().number("seq")).hasValue(2);
        assertThat(back.read()).isEmpty();
    }

    @Test
    @DisplayName("sending to someone who has gone away is not an error")
    void sendingToNobodyIsNoError() {
        MessageStream stream = new MessageStream(new ByteArrayInputStream(new byte[0]), new OutputStream() {
            @Override
            public void write(int octet) throws IOException {
                throw new IOException("gone");
            }
        });

        stream.send(Message.empty());
        stream.send(Message.empty());
    }
}
