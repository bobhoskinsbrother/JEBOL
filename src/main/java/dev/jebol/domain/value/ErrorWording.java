package dev.jebol.domain.value;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public record ErrorWording(Context system) {

    public static final String NOTHING_IN_CATALOGUE =
            "(improperly formatted error)";

    public static ErrorWording none() {
        return new ErrorWording(Context.unbound());
    }

    public Optional<Map<String, Value>> findCategory(String canonicalName) {
        return system.readValueAt("system", "catalog", "errors", canonicalName) instanceof ObjectValue category
                ? Optional.of(category.context().listFieldsExceptSelf())
                : Optional.empty();
    }

    public Optional<Value> wordId(String category, String errorId) {
        Value said = system.readValueAt("system", "catalog", "errors",
                category.toLowerCase(Locale.ROOT), errorId.toLowerCase(Locale.ROOT));
        return said instanceof NoneValue ? Optional.empty() : Optional.of(said);
    }
}
