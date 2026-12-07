package org.jebol.domain.host;

import java.util.Locale;

public enum LocationPrecision {
    COARSE,
    FINE;

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }
}
