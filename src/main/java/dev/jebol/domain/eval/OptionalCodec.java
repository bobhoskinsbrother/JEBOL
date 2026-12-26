package dev.jebol.domain.eval;

import dev.jebol.domain.value.Value;

public interface OptionalCodec {

    String codecName();

    Codecs.Answer run(Codecs.Action action, Value data);
}
