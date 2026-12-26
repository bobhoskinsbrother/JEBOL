package dev.jebol.debug.dap;

public interface RunFollower {

    void began(int run);

    void ended(int run, String how);

    void appPrinted(String text);
}
