package dev.jebol.domain.eval;

import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.Raised;

final class StackCheck {

    private static final int WALKS_THAT_ALWAYS_FIT = 16;
    private static final int WALKS_BETWEEN_CHECKS = 2;
    private static final int WALKS_A_LOOP_MAY_OPEN_AGAIN = 8;

    private final MachinePort machine;
    private int walksKnownToFit = WALKS_THAT_ALWAYS_FIT;

    StackCheck(MachinePort machine) {
        this.machine = machine;
    }

    void refuseIfFull(int walksOpen) {
        if (walksOpen < walksKnownToFit - WALKS_A_LOOP_MAY_OPEN_AGAIN) {
            walksKnownToFit = Math.max(WALKS_THAT_ALWAYS_FIT, walksOpen);
        }
        if (walksOpen < walksKnownToFit + WALKS_BETWEEN_CHECKS) {
            return;
        }
        if (machine.isStackNearlyFull()) {
            throw Raised.of(EvaluationFailure.STACK_OVERFLOW);
        }
        walksKnownToFit = walksOpen;
    }
}
