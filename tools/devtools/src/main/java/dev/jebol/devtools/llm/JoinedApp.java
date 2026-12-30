package dev.jebol.devtools.llm;

record JoinedApp(LocalService.RunningApp open) implements AppsProcess {

    @Override
    public int awaitPort() {
        return open.port();
    }

    @Override
    public String address() {
        return open.address();
    }

    @Override
    public void requireStarted() {
    }

    @Override
    public boolean isOurs() {
        return false;
    }

    @Override
    public void close() {
    }
}
