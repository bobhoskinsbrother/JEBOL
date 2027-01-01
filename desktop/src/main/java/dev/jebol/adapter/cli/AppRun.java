package dev.jebol.adapter.cli;

public interface AppRun {

    enum Ending {
        FINISHED,
        QUIT,
        FAILED,
        STOPPED
    }

    record Ended(Ending ending, int status, boolean showedWindow) {
    }

    Ended run(Runnable scriptBegins);

    void end();
}
