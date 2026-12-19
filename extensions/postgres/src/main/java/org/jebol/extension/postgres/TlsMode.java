package org.jebol.extension.postgres;

import java.util.Arrays;
import java.util.Locale;

enum TlsMode {
    DISABLE, PREFER, REQUIRE;

    static TlsMode parse(String written) {
        String wanted = written.strip().toUpperCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            return DISABLE;
        }
        return Arrays.stream(values()).filter(mode -> mode.name().equals(wanted)).findFirst()
                .orElseThrow(() -> PostgresFailure.cannotConnect("sslmode is disable, prefer or require"));
    }
}
