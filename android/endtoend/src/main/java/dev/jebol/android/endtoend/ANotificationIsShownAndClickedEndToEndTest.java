package dev.jebol.android.endtoend;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ANotificationIsShownAndClickedEndToEndTest {

    private static final Duration PATIENCE = Duration.ofSeconds(30);
    private static final String PERMISSION = "android.permission.POST_NOTIFICATIONS";
    private static final Pattern DENY = Pattern.compile("(?i)don.t allow");

    private final String title = "Message " + UUID.randomUUID().toString().substring(0, 8);
    private TheApp app;

    @AfterEach
    void closeTheShadeAndAllow() {
        if (app != null) {
            app.pressHome();
            app.shell("cmd notification cancel_all " + TheApp.PACKAGE);
            app.shell("pm grant " + TheApp.PACKAGE + " " + PERMISSION);
        }
    }

    private void clickTheNotification() {
        app.device().openNotification();
        UiObject2 shown = app.device().wait(Until.findObject(By.text(title)), PATIENCE.toMillis());
        assertThat(shown).as("the notification titled " + title + " in the shade").isNotNull();
        shown.click();
    }

    @Test
    @DisplayName("a script's notification is in the shade, and a click on it brings the app back and is heard with the tag")
    void aClickIsHeardByTheRunningApp() {
        TheApp.notLaunched().shell("pm grant " + TheApp.PACKAGE + " " + PERMISSION);
        app = TheApp.launchedAfresh(String.format("""
                n: open notification://
                write n [title: "%s" body: "From Ada" tag: "inbox"]
                heard: none
                n/awake: func [event] [heard: event true]
                print "shown"
                wait [n 60]
                print ["heard" heard/type heard/data]
                """, title));
        app.waitForLineStarting("shown", PATIENCE);
        app.pressHome();

        clickTheNotification();

        assertThat(app.waitForLineStarting("heard", PATIENCE)).isEqualTo("heard active inbox");
        app.waitUntilInFront();
    }

    @Test
    @DisplayName("a notification swiped away is heard as close, with the tag")
    void aSwipeIsHeardAsClose() {
        TheApp.notLaunched().shell("pm grant " + TheApp.PACKAGE + " " + PERMISSION);
        app = TheApp.launchedAfresh(String.format("""
                n: open notification://
                write n [title: "%s" tag: "inbox"]
                heard: none
                n/awake: func [event] [heard: event true]
                print "shown"
                wait [n 60]
                print ["heard" heard/type heard/data]
                """, title));
        app.waitForLineStarting("shown", PATIENCE);
        app.device().openNotification();
        UiObject2 shown = app.device().wait(Until.findObject(By.text(title)), PATIENCE.toMillis());
        assertThat(shown).as("the notification titled " + title + " in the shade").isNotNull();

        shown.swipe(Direction.RIGHT, 1.0f);

        assertThat(app.waitForLineStarting("heard", PATIENCE)).isEqualTo("heard close inbox");
    }

    @Test
    @DisplayName("a click on a notification whose app has quit starts it, and the script it starts hears the click")
    void aClickStartsAnAppThatQuit() {
        TheApp.notLaunched().shell("pm grant " + TheApp.PACKAGE + " " + PERMISSION);
        String firstRun = "first-run-" + UUID.randomUUID();
        app = TheApp.launchedAfresh(String.format("""
                n: open notification://
                heard: none
                n/awake: func [event] [heard: event true]
                if not exists? %%%1$s [
                    write %%%1$s ""
                    write n [title: "%2$s" tag: "later"]
                    print "shown, quitting"
                    quit
                ]
                wait [n 60]
                print ["heard" heard/type heard/data]
                """, firstRun, title));
        app.waitForLineStarting("shown, quitting", PATIENCE);
        app.device().wait(Until.gone(By.pkg(TheApp.PACKAGE).depth(0)), PATIENCE.toMillis());
        app.endTheProcess();

        clickTheNotification();

        assertThat(app.waitForLineStarting("heard", PATIENCE)).isEqualTo("heard active later");
    }

    @Test
    @DisplayName("a user who will not allow notifications is the user's refusal, cannot-open")
    void aRefusalIsCannotOpen() {
        TheApp.notLaunched().shell("pm revoke " + TheApp.PACKAGE + " " + PERMISSION);
        TheApp.notLaunched().shell("pm clear-permission-flags " + TheApp.PACKAGE + " " + PERMISSION
                + " user-set user-fixed");
        app = TheApp.launchedAfresh("""
                e: try [write notification:// [title: "Backup"]]
                print ["refused" e/id e/arg2]
                """);

        UiObject2 deny = app.device().wait(Until.findObject(By.text(DENY)), PATIENCE.toMillis());
        assertThat(deny).as("Android's prompt to allow notifications").isNotNull();
        deny.click();

        assertThat(app.waitForLineStarting("refused", PATIENCE)).isEqualTo("refused cannot-open the user refused");
    }
}
