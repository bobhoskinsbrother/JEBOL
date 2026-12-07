package org.jebol.android.endtoend;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ALocationReachesTheExampleAppEndToEndTest {

    private static final String IDENTITY = "org.jebol.example.notes";
    private static final String SHELL = "com.android.shell";
    private static final Duration PATIENCE = Duration.ofSeconds(60);
    private static final List<String> PROVIDERS = List.of("fused", "gps", "network");
    private static final String PERMISSION_DIALOG = "com.android.permissioncontroller:id/";

    private final TheApp shell = TheApp.notLaunched();
    private TheApp app;

    private void forgetEveryAnswer() {
        for (String permission : List.of("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION")) {
            shell.shell("pm revoke " + IDENTITY + " android.permission." + permission);
            shell.shell("pm clear-permission-flags " + IDENTITY + " android.permission." + permission
                    + " user-set user-fixed");
        }
    }

    @BeforeEach
    void placeTheDevice() {
        forgetEveryAnswer();
        shell.shell("appops set " + SHELL + " android:mock_location allow");
        shell.shell("cmd location set-location-enabled true");
        for (String provider : PROVIDERS) {
            shell.shell("cmd location providers add-test-provider " + provider);
            shell.shell("cmd location providers set-test-provider-enabled " + provider + " true");
            shell.shell("cmd location providers set-test-provider-location " + provider
                    + " --location 52.5163,13.3777 --accuracy 12");
        }
    }

    @AfterEach
    void giveTheDeviceBack() {
        if (app != null) {
            app.endProcess();
        }
        for (String provider : PROVIDERS) {
            shell.shell("cmd location providers remove-test-provider " + provider);
        }
        shell.shell("cmd location set-location-enabled true");
        shell.shell("appops set " + SHELL + " android:mock_location default");
        forgetEveryAnswer();
    }

    private void tapWhereAmI() {
        app = TheApp.launchedAfreshFromPackage(IDENTITY);
        String line = app.waitForLineStarting("locator-at ", PATIENCE);
        app.tapAt(app.readPairAfter(line, "locator-at "));
    }

    private void answerThePrompt(String button) {
        UiObject2 answer = app.device().wait(Until.findObject(By.res(PERMISSION_DIALOG + button)), PATIENCE.toMillis());
        assertThat(answer).as("the permission dialog's " + button).isNotNull();
        answer.click();
    }

    @Test
    @DisplayName("Where am I asks the user under the permission its app.reb uses, and allowing it answers a coarse position")
    void allowingAnswersThePosition() {
        tapWhereAmI();

        answerThePrompt("permission_allow_foreground_only_button");

        assertThat(app.waitForLineStarting("located ", PATIENCE)).startsWith("located 52.").endsWith(" coarse");
    }

    @Test
    @DisplayName("the user saying no is cannot-open")
    void refusingIsCannotOpen() {
        tapWhereAmI();

        answerThePrompt("permission_deny_button");

        assertThat(app.waitForLineStarting("not located ", PATIENCE)).startsWith("not located cannot-open");
    }

    @Test
    @DisplayName("location switched off is no-service, and nothing is asked")
    void offIsNoService() {
        shell.shell("cmd location set-location-enabled false");

        tapWhereAmI();

        assertThat(app.waitForLineStarting("not located ", PATIENCE)).isEqualTo("not located no-service location");
        assertThat(app.device().hasObject(By.pkg("com.google.android.permissioncontroller")))
                .as("a permission dialog").isFalse();
        assertThat(app.device().hasObject(By.res(PERMISSION_DIALOG + "permission_deny_button")))
                .as("a permission dialog's buttons").isFalse();
    }
}
