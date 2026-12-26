package dev.jebol.domain.eval;

interface CallSite {

    String nameInArgumentError();

    default void enter() {
    }
}
