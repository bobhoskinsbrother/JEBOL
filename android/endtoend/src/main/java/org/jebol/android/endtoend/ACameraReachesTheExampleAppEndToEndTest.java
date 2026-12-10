package org.jebol.android.endtoend;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ACameraReachesTheExampleAppEndToEndTest {

    private static final String IDENTITY = "org.jebol.example.notes";
    private static final Duration PATIENCE = Duration.ofSeconds(60);
    private static final String PERMISSION_DIALOG = "com.android.permissioncontroller:id/";

    private final TheApp shell = TheApp.notLaunched();
    private TheApp app;

    private void forgetEveryAnswer() {
        shell.shell("pm revoke " + IDENTITY + " android.permission.CAMERA");
        shell.shell("pm clear-permission-flags " + IDENTITY + " android.permission.CAMERA user-set user-fixed");
    }

    @BeforeEach
    void startUnasked() {
        forgetEveryAnswer();
    }

    @AfterEach
    void giveTheDeviceBack() {
        if (app != null) {
            app.endProcess();
        }
        forgetEveryAnswer();
    }

    private void launch() {
        app = TheApp.launchedAfreshFromPackage(IDENTITY);
        app.waitForLineStarting("photo-at ", PATIENCE);
    }

    private void tap(String button) {
        String line = app.waitForLineStarting(button + "-at ", PATIENCE);
        app.tapAt(app.readPairAfter(line, button + "-at "));
    }

    private void answerThePrompt(String button) {
        UiObject2 answer = app.device().wait(Until.findObject(By.res(PERMISSION_DIALOG + button)), PATIENCE.toMillis());
        assertThat(answer).as("the permission dialog's " + button).isNotNull();
        answer.click();
    }

    @Test
    @DisplayName("Cameras lists the emulator's back and front cameras, which needs no permission")
    void listsTheCameras() {
        launch();

        tap("cameras");

        assertThat(app.waitForLineStarting("camera 1: ", PATIENCE)).contains("(back)").contains("2: ").contains("(front)");
    }

    @Test
    @DisplayName("starting the camera asks the user under the permission its app.reb uses, and allowing it streams frames and takes a photo")
    void allowingStreamsAndTakesAPhoto() {
        launch();

        tap("camera");
        answerThePrompt("permission_allow_foreground_only_button");

        assertThat(app.waitForLineStartingAndHolding("camera ", " a second, frame 3", PATIENCE)).contains(" at ");
        tap("photo");
        assertThat(app.waitForLineStarting("camera Photo ", PATIENCE)).contains(" saved as ");
        tap("camera");
        assertThat(app.waitForLineStarting("camera Camera off", PATIENCE)).isEqualTo("camera Camera off");
    }

    @Test
    @DisplayName("the user saying no is cannot-open")
    void refusingIsCannotOpen() {
        launch();

        tap("camera");
        answerThePrompt("permission_deny_button");

        assertThat(app.waitForLineStarting("camera Camera refused: ", PATIENCE))
                .isEqualTo("camera Camera refused: cannot-open the user refused");
    }
}
