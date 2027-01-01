package dev.jebol.adapter.web;

import org.teavm.jso.JSBody;

import java.util.TimeZone;

final class BrowserZone {

    private BrowserZone() {
    }

    static void becomeDefault() {
        TimeZone.setDefault(TimeZone.getTimeZone(nameOfZone()));
    }

    @JSBody(script = "return new Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';")
    private static native String nameOfZone();
}
