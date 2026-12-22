package org.jebol.domain.eval;

import org.jebol.domain.value.Value;

public interface OptionalCodec {

    String codecName();

    Codecs.Answer run(Codecs.Action action, Value data);
}
