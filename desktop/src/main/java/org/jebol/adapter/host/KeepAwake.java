package org.jebol.adapter.host;

public interface KeepAwake {

    void hold();

    void release();

    static KeepAwake none() {
        return new KeepAwake() {

            @Override
            public void hold() {
            }

            @Override
            public void release() {
            }
        };
    }
}
