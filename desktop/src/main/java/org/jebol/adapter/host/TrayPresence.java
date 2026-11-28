package org.jebol.adapter.host;

public interface TrayPresence {

    void show(String purpose);

    void hide();

    static TrayPresence none() {
        return new TrayPresence() {

            @Override
            public void show(String purpose) {
            }

            @Override
            public void hide() {
            }
        };
    }
}
