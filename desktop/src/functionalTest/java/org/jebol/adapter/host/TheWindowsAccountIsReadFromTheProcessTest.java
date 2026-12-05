package org.jebol.adapter.host;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "a security identifier is Windows' name for an account")
class TheWindowsAccountIsReadFromTheProcessTest {

    private static final String QUOTE = String.valueOf('"');
    private static final String COMMA = ",";

    private static String sidWhoamiGives() throws IOException, InterruptedException {
        Process asking = new ProcessBuilder("whoami", "/user", "/fo", "csv", "/nh").redirectErrorStream(true).start();
        String said = new String(asking.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        assertThat(asking.waitFor()).as(said).isZero();
        return said.substring(said.lastIndexOf(COMMA) + 1).replace(QUOTE, "");
    }

    @Test
    @DisplayName("the process's user is the security identifier whoami gives for it")
    void theSidIsWhoamis() throws Exception {
        String sid = WindowsAccount.currentUserSid().orElseThrow();

        assertThat(sid).startsWith("S-1-5-").isEqualTo(sidWhoamiGives());
    }

    @Test
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC}, because = "only Windows names an account by a security identifier")
    @DisplayName("elsewhere there is no security identifier to give")
    void noSidElsewhere() {
        assertThat(WindowsAccount.currentUserSid()).isEmpty();
    }
}
