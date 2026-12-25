package org.jebol.dev;

final class ToolRefused extends RuntimeException {

    private static final long serialVersionUID = 1L;

    ToolRefused(String why) {
        super(why);
    }
}
