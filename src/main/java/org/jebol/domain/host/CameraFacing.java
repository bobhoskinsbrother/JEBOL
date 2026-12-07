package org.jebol.domain.host;

import java.util.Locale;

public enum CameraFacing {
    FRONT,
    BACK,
    EXTERNAL;

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }
}
