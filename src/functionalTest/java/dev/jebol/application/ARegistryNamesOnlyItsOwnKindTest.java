package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class ARegistryNamesOnlyItsOwnKindTest {

    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withNetwork(new ACannedPeer().closingOnceAllIsSaid()),
            OutputPort.discard(),
            Bounds.standard().withTimeLimit(Duration.ofSeconds(60))
                    .grant(HostService.NETWORK).grant(HostService.CLOCK));

    private String queueAfterAnswerNaming(String links) {
        String source = String.format("""
                rdap: import 'rdap
                links: copy []
                foreach address %s [
                    append links make map! compose [type: "application/rdap+json" rel: "related" href: (address)]
                ]
                rdap/rdap-cache/(https://rdap.iana.org/domain/test): make map! compose/only [links: (links)]
                write rdap:// "a.test"
                either 5 < length? rdap/rdap-que [length? rdap/rdap-que] [rdap/rdap-que]""", links);
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("an answer is followed only to https, and to nothing else it names")
    void followsHttpsAlone() {
        assertThat(queueAfterAnswerNaming("""
                [{https://rdap.example/} {http://127.0.0.1/admin/} {file:///etc/passwd/} {tcp://127.0.0.1:22/}]"""))
                .isEqualTo("[https://rdap.example/domain/a.test]");
    }

    @Test
    @DisplayName("and to no more than ten addresses for one question")
    void followsSoMany() {
        assertThat(queueAfterAnswerNaming("""
                collect [repeat n 300 [keep ajoin [{https://rdap.example/} n]]]"""))
                .isEqualTo("10");
    }
}
