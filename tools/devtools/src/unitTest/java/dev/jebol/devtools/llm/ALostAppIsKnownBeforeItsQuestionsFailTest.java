package dev.jebol.devtools.llm;

import dev.jebol.debug.dap.Message;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(10)
class ALostAppIsKnownBeforeItsQuestionsFailTest {

    @Test
    @DisplayName("whoever is told that a question has no answer finds the app lost already")
    void isLostFirst() throws IOException {
        Debuggee debuggee = new Debuggee();
        PipedOutputStream fromApp = new PipedOutputStream();
        DebuggerLine line = new DebuggerLine(new PipedInputStream(fromApp), OutputStream.nullOutputStream(), debuggee);
        var wasLost = line.send("initialize", Message.empty()).handle((answer, failure) -> debuggee.isLost());

        fromApp.close();

        assertThat(wasLost.join()).isTrue();
    }
}
