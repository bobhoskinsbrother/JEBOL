package org.jebol.adapter.web;

import org.jebol.adapter.host.DrawingJson;

record TypingMessage(boolean held, String heading) {

    String write() {
        return "{" + DrawingJson.asString("type") + ":" + DrawingJson.asString("typing")
                + "," + DrawingJson.asString("held") + ":" + held
                + "," + DrawingJson.asString("heading") + ":" + DrawingJson.asString(heading) + "}";
    }
}
