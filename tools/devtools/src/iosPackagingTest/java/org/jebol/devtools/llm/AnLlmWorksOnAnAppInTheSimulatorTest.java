package org.jebol.devtools.llm;

import org.jebol.devtools.DeviceCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

@Tag("runs-in-the-simulator")
@Timeout(900)
class AnLlmWorksOnAnAppInTheSimulatorTest {

    private static final String SIMULATOR = System.getProperty("jebol.simulator");

    @TempDir
    Path scratch;

    @AfterEach
    void removeApp() throws Exception {
        DeviceCommand.run(List.of("/usr/bin/xcrun", "simctl", "uninstall", SIMULATOR, AnAppAnLlmWorksOn.IDENTITY));
    }

    @Test
    @DisplayName("an LLM starts an app in the simulator, stops in it, looks into it, changes it, and is told what each save did there")
    void worksOnAnAppInTheSimulator() throws Exception {
        AnLlmWithAnAppOnADevice.changesAndDebugsIt(scratch, "--ios", "ios", SIMULATOR);
    }

    @Test
    @DisplayName("an LLM sees the windows of an app in the simulator, clicks and types in them, and runs the app's tests there")
    void usesTheWindowsInTheSimulator() throws Exception {
        AnLlmWithAnAppOnADevice.seesUsesAndTestsIt(scratch, "--ios", "ios", SIMULATOR);
    }
}
