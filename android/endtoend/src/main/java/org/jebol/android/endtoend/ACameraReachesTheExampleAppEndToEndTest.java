package org.jebol.android.endtoend;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ACameraReachesTheExampleAppEndToEndTest {

    private static final String IDENTITY = "org.jebol.example.notes";
    private static final Duration PATIENCE = Duration.ofSeconds(60);
    private static final String PERMISSION_DIALOG = "com.android.permissioncontroller:id/";
    private static final Pattern NUMBER_AND_FACING = Pattern.compile("(\\d+): [^(]*\\((\\w+)\\)");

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
    @DisplayName("Cameras lists the device's cameras in the system's order, each facing as the system says, which needs no permission")
    void listsTheCameras() throws CameraAccessException {
        launch();

        tap("cameras");

        String listed = app.waitForLineStarting("camera 1: ", PATIENCE);
        List<String> numbersAndFacings = new ArrayList<>();
        Matcher each = NUMBER_AND_FACING.matcher(listed);
        while (each.find()) {
            numbersAndFacings.add(each.group(1) + " " + each.group(2));
        }
        assertThat(numbersAndFacings).containsExactlyElementsOf(systemsNumbersAndFacings());
    }

    private static List<String> systemsNumbersAndFacings() throws CameraAccessException {
        CameraManager manager = InstrumentationRegistry.getInstrumentation().getContext()
                .getSystemService(CameraManager.class);
        String[] ids = manager.getCameraIdList();
        List<String> expected = new ArrayList<>();
        for (int at = 0; at < ids.length; at++) {
            Integer lens = manager.getCameraCharacteristics(ids[at]).get(CameraCharacteristics.LENS_FACING);
            expected.add((at + 1) + " " + facingWord(lens));
        }
        return expected;
    }

    private static String facingWord(Integer lens) {
        if (lens == null) {
            return "external";
        }
        return switch (lens) {
            case CameraCharacteristics.LENS_FACING_BACK -> "back";
            case CameraCharacteristics.LENS_FACING_FRONT -> "front";
            default -> "external";
        };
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
