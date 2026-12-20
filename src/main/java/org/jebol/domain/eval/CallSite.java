package org.jebol.domain.eval;

interface CallSite {

    String nameInArgumentError();

    default void enter() {
    }
}
