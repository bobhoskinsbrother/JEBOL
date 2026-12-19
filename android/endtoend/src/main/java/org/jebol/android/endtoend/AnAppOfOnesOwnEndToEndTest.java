package org.jebol.android.endtoend;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AnAppOfOnesOwnEndToEndTest {

    private static final String IDENTITY = "org.jebol.example.notes";
    private static final Duration PATIENCE = Duration.ofSeconds(60);

    private TheApp app;

    @AfterEach
    void endTheApp() {
        if (app != null) {
            app.endProcess();
        }
    }

    @Test
    @DisplayName("the example app jebol-devtools packaged is installed under its own identity, version and label")
    void itIsInstalledUnderItsOwnIdentity() throws PackageManager.NameNotFoundException {
        PackageManager packages = InstrumentationRegistry.getInstrumentation().getContext().getPackageManager();

        PackageInfo installed = packages.getPackageInfo(IDENTITY, 0);

        assertThat(installed.versionName).isEqualTo("1.0.0");
        assertThat(installed.getLongVersionCode()).isEqualTo(1L);
        assertThat(packages.getApplicationLabel(installed.applicationInfo).toString()).isEqualTo("Notes");
    }

    @Test
    @DisplayName("the example app opens from its launcher, runs its own script, and hears a tap on its button")
    void itRunsItsOwnScript() {
        app = TheApp.launchedAfreshFromPackage(IDENTITY);
        app.waitForLineStarting("open", PATIENCE);
        String line = app.waitForLineStarting("button-at ", PATIENCE);
        int[] button = app.readPairAfter(line, "button-at ");
        assertThat(button[0] * 2).as("the example's button, from its left margin to its right, is on the screen")
                .isLessThanOrEqualTo(app.viewWidthInDp() + 2);
        int[] preview = app.readPairAfter(app.waitForLineStarting("preview-corner-at ", PATIENCE), "preview-corner-at ");
        assertThat(preview[0]).as("the example's camera preview ends on the screen")
                .isLessThanOrEqualTo(app.viewWidthInDp());

        app.tapAt(button);

        assertThat(app.waitForLineStarting("notes 1", PATIENCE)).isEqualTo("notes 1");
    }

    @Test
    @DisplayName("the example app's reminder is in the shade, under the permission its app.reb uses, and a click on it is heard")
    void itsReminderIsShownAndHeard() {
        TheApp.notLaunched().shell("pm grant " + IDENTITY + " android.permission.POST_NOTIFICATIONS");
        app = TheApp.launchedAfreshFromPackage(IDENTITY);
        String line = app.waitForLineStarting("reminder-at ", PATIENCE);

        app.tapAt(app.readPairAfter(line, "reminder-at "));
        assertThat(app.waitForLineStarting("reminded", PATIENCE)).isEqualTo("reminded");
        app.device().openNotification();
        UiObject2 reminder = app.device().wait(Until.findObject(By.text("You have 0 notes")), PATIENCE.toMillis());
        assertThat(reminder).as("the example app's reminder in the shade").isNotNull();
        reminder.click();

        assertThat(app.waitForLineStarting("heard ", PATIENCE)).isEqualTo("heard active notes");
    }
}
