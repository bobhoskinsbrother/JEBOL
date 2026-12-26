package dev.jebol.domain.value;

public enum Protection {
    OPEN,
    PROTECTED,
    PROTECTED_FOR_GOOD;

    public Protection changeTo(Protection wanted) {
        return this == PROTECTED_FOR_GOOD ? this : wanted;
    }

    public boolean refusesChange() {
        return this != OPEN;
    }
}
