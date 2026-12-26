package dev.jebol.application;

import dev.jebol.domain.eval.Postbox;

@FunctionalInterface
public interface StartExtension {

    void start(Postbox postbox);
}
