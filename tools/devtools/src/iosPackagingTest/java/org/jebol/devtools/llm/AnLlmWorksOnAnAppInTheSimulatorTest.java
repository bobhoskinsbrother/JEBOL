package org.jebol.devtools.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

@Tag("runs-in-the-simulator")
@Timeout(900)
class AnLlmWorksOnAnAppInTheSimulatorTest {

    @TempDir
    Path scratch;

    @Test
    @DisplayName("an LLM starts an app in the simulator, stops in it, looks into it, changes it, and is told what each save did there")
    void worksOnAnAppInTheSimulator() throws Exception {
        AnLlmWithAnAppOnADevice.changesAndDebugsIt(scratch, "--ios", "ios", System.getProperty("jebol.simulator"));
    }
}
