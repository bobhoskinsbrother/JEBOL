package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Encodings;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.CharacterValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.Value;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

public abstract class PercentEncodingNative extends EncodingNative {

    private static final int ESCAPE_UNLESS_ASKED = '%';

    private static final int HIGHEST_OCTET = 0xFF;

    protected PercentEncodingNative(Encodings encodings) {
        super(encodings);
    }

    protected byte[] escapeIn(List<Value> arguments, Set<String> refinements) {
        int codepoint = refinementArgument("escape", 0, arguments, refinements)
                .map(asked -> ((CharacterValue) asked).codepoint())
                .orElse(ESCAPE_UNLESS_ASKED);
        return arguments.get(0) instanceof BinaryValue && codepoint <= HIGHEST_OCTET
                ? new byte[] {(byte) codepoint}
                : new String(Character.toChars(codepoint)).getBytes(StandardCharsets.UTF_8);
    }

    protected Value asSameKindAs(Value original, byte[] octets) {
        return original instanceof AnyStringValue text
                ? text.wrap(new String(octets, StandardCharsets.UTF_8))
                : BinaryValue.ofBytes(octets);
    }
}
