package org.jebol.debug.dap;

public record AppRunningAlready(Runnable ending) implements DebuggedApp {

    @Override
    public void launch(Launch asked) {
        throw new IllegalArgumentException("the app is running already: use attach");
    }

    @Override
    public void attach() {
    }

    @Override
    public void begin() {
    }

    @Override
    public void startAgain() {
    }

    @Override
    public void end() {
        ending.run();
    }

    @Override
    public boolean endsWithItsEditor() {
        return false;
    }
}
