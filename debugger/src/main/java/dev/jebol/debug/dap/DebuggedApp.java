package dev.jebol.debug.dap;

public interface DebuggedApp {

    String NOT_WATCHED = "the files of this app are not watched";

    void launch(Launch asked);

    void attach();

    void begin();

    void startAgain();

    void end();

    boolean endsWithItsEditor();

    default RunningCopy checkFiles(RunFollower follower) {
        throw new IllegalArgumentException(NOT_WATCHED);
    }

    default void forgetFollower(RunFollower follower) {
    }

    default void tellOthers(String by, String text) {
    }
}
