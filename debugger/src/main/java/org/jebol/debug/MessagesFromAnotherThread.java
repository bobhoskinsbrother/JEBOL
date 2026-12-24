package org.jebol.debug;

final class MessagesFromAnotherThread implements EditorsMessages {

    private boolean hasRequest;

    @Override
    public synchronized void awaitNext() throws InterruptedException {
        while (!hasRequest) {
            wait();
        }
        hasRequest = false;
    }

    @Override
    public void takeArrived() {
    }

    @Override
    public synchronized void noteRequest() {
        hasRequest = true;
        notifyAll();
    }
}
