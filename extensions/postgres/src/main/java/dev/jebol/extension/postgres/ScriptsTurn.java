package dev.jebol.extension.postgres;

import java.util.function.BooleanSupplier;

final class ScriptsTurn {

    private int waiting;

    private boolean givenUp;

    synchronized void startWaiting() {
        waiting++;
        notifyAll();
    }

    synchronized void stopWaiting() {
        waiting--;
    }

    synchronized void giveUp() {
        givenUp = true;
        notifyAll();
    }

    synchronized void lookAgain() {
        notifyAll();
    }

    synchronized void awaitUnlessHurried(BooleanSupplier taken) {
        while (!givenUp && waiting == 0 && !taken.getAsBoolean()) {
            try {
                wait();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
