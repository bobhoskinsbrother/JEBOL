package org.jebol.adapter.host;

import java.util.Locale;
import java.util.Properties;
import java.util.function.BooleanSupplier;

public final class HeadlessStart {

    private static final String HEADLESS = "java.awt.headless";

    private HeadlessStart() {
    }

    public static void chooseForThisProcess() {
        chooseFor(System.getProperty("os.name", ""), MacWindowServer::isReachable, System.getProperties());
    }

    static void chooseFor(String systemName, BooleanSupplier windowServerReachable, Properties properties) {
        if (properties.containsKey(HEADLESS) || !systemName.toLowerCase(Locale.ROOT).startsWith("mac")) {
            return;
        }
        if (!windowServerReachable.getAsBoolean()) {
            properties.setProperty(HEADLESS, "true");
        }
    }
}
