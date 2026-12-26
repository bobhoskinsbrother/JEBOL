package dev.jebol.devtools.llm;

import dev.jebol.devtools.AndroidSdk;
import dev.jebol.devtools.DeviceCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

@Tag("runs-on-a-phone")
@Timeout(900)
class AnLlmWorksOnAnAppOnAPhoneTest {

    private static final String PHONE = System.getProperty("jebol.phone");
    private static final Path ADB = AndroidSdk.find(System.getenv()).orElseThrow().resolve("platform-tools/adb");

    @TempDir
    Path scratch;

    @AfterEach
    void removeApp() throws Exception {
        DeviceCommand.run(List.of(ADB.toString(), "-s", PHONE, "uninstall", AnAppAnLlmWorksOn.IDENTITY));
    }

    @Test
    @DisplayName("an LLM starts an app on a phone, stops in it, looks into it, changes it, and is told what each save did there")
    void worksOnAnAppOnThePhone() throws Exception {
        AnLlmWithAnAppOnADevice.changesAndDebugsIt(scratch, "--android", "android", PHONE);
    }

    @Test
    @DisplayName("an LLM sees the windows of an app on a phone, clicks and types in them, and runs the app's tests there")
    void usesTheWindowsOnThePhone() throws Exception {
        AnLlmWithAnAppOnADevice.seesUsesAndTestsIt(scratch, "--android", "android", PHONE);
    }
}
