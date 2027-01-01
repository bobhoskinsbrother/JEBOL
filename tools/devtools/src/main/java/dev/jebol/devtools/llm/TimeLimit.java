package dev.jebol.devtools.llm;

import java.time.Duration;

record TimeLimit(Duration longest, long began) {

    static TimeLimit startingNow(Duration longest) {
        return new TimeLimit(longest, System.nanoTime());
    }

    Duration left() {
        Duration left = longest.minusNanos(System.nanoTime() - began);
        return left.isNegative() ? Duration.ZERO : left;
    }

    Duration leftAtMost(Duration most) {
        Duration left = left();
        return left.compareTo(most) < 0 ? left : most;
    }

    boolean isOver() {
        return left().isZero();
    }
}
