package org.jebol.devtools.llm;

import org.jebol.debug.dap.Message;

import java.util.List;

final class RequestRefused extends Exception {

    private static final long serialVersionUID = 1L;
    private static final int UNREADABLE = -32700;
    private static final int NO_SUCH_METHOD = -32601;
    private static final int MAKES_NO_SENSE = -32602;
    private static final int UNKNOWN_VERSION = -32022;
    private static final int NO_RESOURCE_AFTER_HANDSHAKE = -32002;

    private final transient Message error;

    private RequestRefused(int code, String why, Message error) {
        super(why);
        this.error = Message.empty().with("code", code).with("message", why).with("data", error);
    }

    static RequestRefused unreadable(String why) {
        return new RequestRefused(UNREADABLE, why, Message.empty());
    }

    static RequestRefused noSuchMethod(String method) {
        return new RequestRefused(NO_SUCH_METHOD, "there is no method " + method, Message.empty());
    }

    static RequestRefused makesNoSense(String why) {
        return new RequestRefused(MAKES_NO_SENSE, why, Message.empty());
    }

    static RequestRefused unknownVersion(String requested, List<String> supported) {
        return new RequestRefused(UNKNOWN_VERSION, "Unsupported protocol version",
                Message.empty().with("supported", supported).with("requested", requested));
    }

    static RequestRefused noResource(String address, boolean handsWereShaken) {
        return new RequestRefused(handsWereShaken ? NO_RESOURCE_AFTER_HANDSHAKE : MAKES_NO_SENSE,
                "Resource not found", Message.empty().with("uri", address));
    }

    Message error() {
        return error;
    }
}
