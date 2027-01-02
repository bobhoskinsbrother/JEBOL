package dev.jebol.testing;

public enum Needs {

    CHROME_WITH_EXNREF("the web build's WebAssembly needs exnref, which Chrome has from 137"),
    GNOME_DESKTOP("GNOME's notification banners are shown and clicked only in a signed-in, unlocked GNOME session"
            + " with a monitor on, which an Xvfb display is not"),
    HOMEBREW_WITH_JAVA("Homebrew installs the command beside the Java it names, which is a large download of its own");

    private final String reason;

    Needs(String reason) {
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
