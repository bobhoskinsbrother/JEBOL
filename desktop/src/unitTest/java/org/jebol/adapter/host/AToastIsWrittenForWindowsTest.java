package org.jebol.adapter.host;

import org.jebol.domain.host.Notification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AToastIsWrittenForWindowsTest {

    @Test
    @DisplayName("a toast carries the title, the body and, in launch, the key its click is heard by")
    void carriesTitleBodyAndKey() {
        assertThat(ToastXml.of(new Notification("tinbox", "New message", Optional.of("From Ada")))).isEqualTo("""
                <toast launch="tinbox"><visual><binding template="ToastGeneric">\
                <text>New message</text><text>From Ada</text></binding></visual></toast>""");
    }

    @Test
    @DisplayName("a toast with no body has the title alone")
    void hasNoBody() {
        assertThat(ToastXml.of(new Notification("tinbox", "Backup", Optional.empty()))).isEqualTo("""
                <toast launch="tinbox"><visual><binding template="ToastGeneric">\
                <text>Backup</text></binding></visual></toast>""");
    }

    @Test
    @DisplayName("what the script wrote is text, never markup, in the title, the body and the key")
    void escapesWhatTheScriptWrote() {
        assertThat(ToastXml.of(new Notification("t\"<a&b>'", "<b>Tom & Jerry</b>", Optional.of("1 < 2"))))
                .contains("launch=\"t&quot;&lt;a&amp;b&gt;&apos;\"")
                .contains("<text>&lt;b&gt;Tom &amp; Jerry&lt;/b&gt;</text>")
                .contains("<text>1 &lt; 2</text>");
    }

    @Test
    @DisplayName("a key up to 64 characters is its own tag; a longer one gets a tag of 64 that is the same each time")
    void aLongKeyIsShortenedTheSameWay() {
        String sixtyFour = "t" + "a".repeat(63);
        String longer = "t" + "a".repeat(100);

        assertThat(ToastXml.tagFor("tinbox")).isEqualTo("tinbox");
        assertThat(ToastXml.tagFor(sixtyFour)).isEqualTo(sixtyFour);
        assertThat(ToastXml.tagFor(longer)).hasSize(64).isEqualTo(ToastXml.tagFor(longer))
                .isNotEqualTo(ToastXml.tagFor(longer + "b"));
    }
}
