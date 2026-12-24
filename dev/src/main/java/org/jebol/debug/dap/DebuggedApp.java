package org.jebol.debug.dap;

public interface DebuggedApp {

    void launch(Launch asked);

    void attach();

    void begin();

    void startAgain();

    void end();

    boolean endsWithItsEditor();
}
