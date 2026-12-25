package org.jebol.devtools.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

@Tag("runs-on-a-phone")
@Timeout(900)
class AnLlmWorksOnAnAppOnAPhoneTest {

    @TempDir
    Path scratch;

    @Test
    @DisplayName("an LLM starts an app on a phone, stops in it, looks into it, changes it, and is told what each save did there")
    void worksOnAnAppOnThePhone() throws Exception {
        AnLlmWithAnAppOnADevice.changesAndDebugsIt(scratch, "--android", "android", System.getProperty("jebol.phone"));
    }
}
