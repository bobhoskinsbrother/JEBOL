package dev.jebol.application;

import dev.jebol.domain.value.Value;

@FunctionalInterface
public interface CommandBehaviour {

    Value answer(Command call);

}