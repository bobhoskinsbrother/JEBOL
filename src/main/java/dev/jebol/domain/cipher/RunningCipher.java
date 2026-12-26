package dev.jebol.domain.cipher;

public interface RunningCipher {

    enum Tagging { NONE, AT_EACH_WRITE, WHEN_FINISHED, WHEN_FINISHED_WHATEVER_RAN_BEFORE }

    int REFUSED = -1;

    int blockOctets();

    boolean start();

    int write(byte[] octets);

    default Tagging tagging() {
        return Tagging.NONE;
    }

    default boolean finish() {
        return true;
    }
}
