package dev.jebol.debug;

public interface EditorsMessages {

    void awaitNext() throws InterruptedException;

    void takeArrived();

    default void noteRequest() {
    }
}
