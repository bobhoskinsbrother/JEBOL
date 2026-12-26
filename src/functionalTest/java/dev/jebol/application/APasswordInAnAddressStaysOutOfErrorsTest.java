package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class APasswordInAnAddressStaysOutOfErrorsTest {

    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withNetwork(AnInterpreter.socket()),
            OutputPort.discard(),
            Bounds.standard().withoutTimeLimit()
                    .grant(HostService.NETWORK).grant(HostService.WEB).grant(HostService.CERTIFICATES));

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "http://bob:s3cret@127.0.0.1:1/a, http://bob@127.0.0.1:1/a",
            "http://bob:s3%40cret@127.0.0.1:1/a?b=c:d@e, http://bob@127.0.0.1:1/a?b=c:d@e",
            "http://127.0.0.1:1/a:b@c, http://127.0.0.1:1/a:b@c",
            "http://bob@127.0.0.1:1/, http://bob@127.0.0.1:1/",
    })
    @DisplayName("an address that cannot be reached is named without its password")
    void namesAddressWithoutPassword(String address, String named) {
        assertThat(answerTo("e: try [read " + address + "] form e/arg1")).isEqualTo('"' + named + '"');
        assertThat(answerTo("form e")).doesNotContain("s3");
    }

    @Test
    @DisplayName("and the password is still there to sign in with")
    void keepsPasswordInSpec() {
        assertThat(answerTo("""
                p: make port! http://bob:s3cret@127.0.0.1:1/
                try [open p]
                p/spec/pass""")).contains("s3cret");
    }
}
