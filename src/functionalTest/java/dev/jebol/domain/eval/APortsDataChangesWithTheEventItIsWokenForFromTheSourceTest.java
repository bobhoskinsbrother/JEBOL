package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class APortsDataChangesWithTheEventItIsWokenForFromTheSourceTest {

    private static String heardFrom(ACannedPeer peer, String handlers, String asked) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withNetwork(peer),
                printed -> {
                },
                Bounds.standard()
                        .withTimeLimit(Duration.ofSeconds(30))
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK));
        String source = String.format("""
                heard: copy []
                message: to binary! "ask"
                port: open tcp://example.com:80
                port/awake: func [event /local port] [
                    port: event/port
                    switch event/type [
                        lookup [open port]
                        %s
                    ]
                    false
                ]
                wait [port 0.2]
                close port
                %s
                """, handlers, asked);
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("bytes that arrive while a message is being sent are there when their read event is handled, before the sent message's own event")
    void bytesThatArriveDuringAWriteAreKept() {
        assertThat(heardFrom(new ACannedPeer().willPushWhileItIsSentTo("news"), """
                connect [write port message]
                read [append heard to string! port/data  clear port/data]
                wrote [append heard 'wrote]
                """, "heard")).isEqualTo("[\"news\" wrote]");
    }

    @Test
    @DisplayName("and what the read event's handler leaves of them is still there after the sent message's event")
    void whatIsLeftOfThemIsKept() {
        assertThat(heardFrom(new ACannedPeer().willPushWhileItIsSentTo("news"), """
                connect [write port message]
                wrote [append heard to string! port/data]
                """, "heard")).isEqualTo("[\"news\"]");
    }

    @Test
    @DisplayName("and they are not added to the message that was sent")
    void bytesThatArriveAreNotAddedToTheMessage() {
        assertThat(heardFrom(new ACannedPeer().willPushWhileItIsSentTo("news"), """
                connect [write port message]
                """, "to string! message")).isEqualTo("\"ask\"");
    }

    @Test
    @DisplayName("two messages that arrive together are each there with their own event")
    void eachEventBringsItsOwnBytes() {
        assertThat(heardFrom(new ACannedPeer().willReply("one").willReply("two"), """
                connect [read port read port]
                read [append heard to string! port/data  clear port/data]
                """, "heard")).isEqualTo("[\"one\" \"two\"]");
    }

    @Test
    @DisplayName("a message that has gone leaves the data none, where nothing arrived")
    void aSentMessageLeavesNone() {
        assertThat(heardFrom(new ACannedPeer(), """
                connect [write port message  append heard port/data = message]
                wrote [append heard port/data]
                """, "heard")).isEqualTo("[#(true) _]");
    }
}
