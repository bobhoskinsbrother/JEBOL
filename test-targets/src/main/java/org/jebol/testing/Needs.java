package org.jebol.testing;

public enum Needs {

    CHROME_WITH_EXNREF("the web build's WebAssembly needs exnref, which Chrome has from 137"),
    NO_WINDOW_SERVER("a Mac process outside the signed-in session has no window server, as a launchd daemon has none"),
    GNOME_DESKTOP("GNOME's notification banners are shown and clicked only in a signed-in, unlocked GNOME session"
            + " with a monitor on, which an Xvfb display is not");

    private final String reason;

    Needs(String reason) {
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
