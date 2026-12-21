package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RebolVersion;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class VersionNative extends DefaultNative {

    private static final List<String> BUILD_FIELDS = List.of(
            "os", "arch", "vendor", "sys", "abi", "compiler", "target", "date", "git", "libc", "os-version");

    @Override
    public String nativeName() {
        return "version";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of();
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("data");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> StringValue.of(refinements.contains("data")
                ? describeLoadably(evaluator)
                : RebolVersion.identification());
    }

    public Value numbered() {
        return RebolVersion.number();
    }

    private String describeLoadably(Evaluator evaluator) {
        Context context = evaluator.systemContext();
        StringBuilder fields = new StringBuilder("Rebol");
        for (String field : List.of("product", "version", "platform")) {
            fields.append(' ').append(Molder.mold(context.readValueAt("system", field)));
        }
        for (String field : BUILD_FIELDS) {
            fields.append(' ').append(Molder.mold(context.readValueAt("system", "build", field)));
        }
        return fields.toString();
    }
}
