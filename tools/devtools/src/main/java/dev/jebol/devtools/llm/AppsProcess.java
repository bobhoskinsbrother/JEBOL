package dev.jebol.devtools.llm;

interface AppsProcess extends AutoCloseable {

    int awaitPort();

    String address();

    void requireStarted();

    boolean isOurs();

    @Override
    void close();
}
