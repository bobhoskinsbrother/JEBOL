package org.jebol.debug;

public interface Answer<T> {

    void gave(T value);

    void refused(Throwable why);
}
