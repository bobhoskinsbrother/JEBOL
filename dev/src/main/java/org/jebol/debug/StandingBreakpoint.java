package org.jebol.debug;

public record StandingBreakpoint(int id, Breakpoint asked, int line) {

    boolean isPlaced() {
        return line != Breakpoint.NOWHERE;
    }

    Breakpoint placed() {
        return asked.moveTo(line);
    }

    StandingBreakpoint moveTo(int another) {
        return new StandingBreakpoint(id, asked, another);
    }
}
