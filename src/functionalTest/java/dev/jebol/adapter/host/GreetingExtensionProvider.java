package dev.jebol.adapter.host;

import dev.jebol.application.Extension;
import dev.jebol.application.ExtensionCommand;
import dev.jebol.application.ExtensionProvider;
import dev.jebol.domain.value.StringValue;

import java.util.List;

public final class GreetingExtensionProvider implements ExtensionProvider {

    @Override
    public Extension provide() {
        return new Extension("greeting", "1.0.0", List.of(
                new ExtensionCommand("greet", "", call -> StringValue.of("hello from a jar"))));
    }
}
