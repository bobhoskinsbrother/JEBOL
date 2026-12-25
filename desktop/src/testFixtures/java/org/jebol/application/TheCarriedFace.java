package org.jebol.application;

import org.jebol.adapter.host.CarriedFaces;

public final class TheCarriedFace {

    private static final CarriedFaces FACES = new CarriedFaces(TheCarriedFont.font());

    private TheCarriedFace() {
    }

    public static CarriedFaces faces() {
        return FACES;
    }
}
