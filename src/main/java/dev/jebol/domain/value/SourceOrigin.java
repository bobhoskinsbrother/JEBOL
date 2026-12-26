package dev.jebol.domain.value;

import java.util.Optional;

public record SourceOrigin(String file, int firstLine) {

    public static Optional<SourceOrigin> findFor(Value source) {
        return switch (source) {
            case BinaryValue octets -> octets.storage().originAt(octets.index());
            case AnyStringValue text -> text.storage().originAt(text.index());
            default -> Optional.empty();
        };
    }
}
