package org.jebol.adapter.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
class ANotificationOnThePageEndToEndTest {

    private static final String SHOWS_AND_LISTENS = """
            n: open notification://
            write n [title: "New message" body: "From Ada" tag: "inbox"]
            heard: none
            n/awake: func [event] [heard: event true]
            print "shown"
            wait [n 30]
            print ["heard" heard/type heard/data]
            """;

    private final PageBrowsers browsers;

    ANotificationOnThePageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @Test
    @DisplayName("write shows it through the service worker with its title, body and key, and a click on it is heard by the open port with the tag")
    void showsAndHearsAClick() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running(SHOWS_AND_LISTENS);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("shown");

            assertThat(operator.readTheNotificationsShown()).containsExactly(
                    Map.of("title", "New message", "body", "From Ada", "tag", "tinbox"));
            operator.clicksTheNotificationTagged("tinbox");

            operator.waitUntilOutputContains("heard active inbox");
        }
    }

    @Test
    @DisplayName("a dismissal is heard as close, with the tag")
    void hearsADismissal() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running(SHOWS_AND_LISTENS);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("shown");

            operator.dismissesTheNotificationTagged("tinbox");

            operator.waitUntilOutputContains("heard close inbox");
        }
    }

    @Test
    @DisplayName("the same tag replaces what was shown, and close takes back what the port showed")
    void replacesAndTakesBack() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                n: open notification://
                write n [title: "One" tag: "a"]
                write n [title: "Two" tag: "a"]
                write n [title: "Three" tag: "b"]
                n/awake: func [event] [true]
                print "shown"
                wait [n 30]
                close n
                print "closed"
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner).opensThePage()) {
            operator.waitUntilOutputContains("shown");
            assertThat(operator.readTheNotificationsShown()).extracting(shown -> shown.get("title"))
                    .containsExactlyInAnyOrder("Two", "Three");

            operator.clicksTheNotificationTagged("ta");

            operator.waitUntilOutputContains("closed");
            assertThat(operator.readTheNotificationsShown()).isEmpty();
        }
    }

    @ParameterizedTest(name = "in {0}")
    @ValueSource(strings = {"chrome", "firefox"})
    @DisplayName("the page asks in a prompt of its own before the browser does, and a no there is the user's refusal")
    void thePagesOwnPromptAnsweredNo(String browserName) throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                e: try [write notification:// [title: "Backup"]]
                print [e/id e/arg2]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, browserName, runner)
                     .whoseBrowserAsksFor("notifications").opensThePage()) {
            operator.waitForThePromptSaying("The app asks to show you notifications.");

            operator.declines();

            operator.waitUntilOutputContains("cannot-open the user refused");
        }
    }

    @Test
    @DisplayName("a browser that denies notifications is the user's refusal, cannot-open")
    void aDenialIsTheUsersRefusal() throws Exception {
        try (ShippedRunner runner = new ShippedRunner().running("""
                e: try [write notification:// [title: "Backup"]]
                print [e/id e/arg2]
                """);
             AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", runner)
                     .whoseBrowserDenies("notifications").opensThePage()) {
            operator.waitUntilOutputContains("cannot-open the user refused");
        }
    }
}
