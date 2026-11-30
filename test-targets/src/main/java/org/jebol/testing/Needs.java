package org.jebol.testing;

public enum Needs {

    CHROME_WITH_EXNREF("the web build's WebAssembly needs exnref, which Chrome has from 137"),
    NO_WINDOW_SERVER("a Mac process outside the signed-in session has no window server, as a launchd daemon has none");

    private final String reason;

    Needs(String reason) {
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
