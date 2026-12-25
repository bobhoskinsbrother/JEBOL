package org.jebol.suite;

import org.jebol.application.PlatformUnderTest;
import org.jebol.domain.eval.Boot;
import org.jebol.domain.eval.BootSources;
import org.jebol.domain.host.JvmDigests;
import org.jebol.domain.value.Catalogue;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.DefinedFunctionValue;
import org.jebol.domain.value.NativeValue;
import org.jebol.domain.value.OperatorValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Value;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

public final class SurfaceReport {

    private SurfaceReport() {
    }

    static void main() {
        for (Datatype datatype : Catalogue.DATATYPES.entries()) {
            System.out.println("DATATYPE " + datatype.literalSpelling());
        }
        listFunctions().forEach(System.out::println);
    }

    static Collection<String> listFunctions() {
        TreeMap<String, String> byName = new TreeMap<>();
        for (ContextSlot slot : Boot.makeStandard(
                PlatformUnderTest.current().machine(), new JvmDigests(), BootSources.none()).start().lib().slots()) {
            describe(slot.value()).ifPresent(
                    shape -> byName.put(slot.canonical(), slot.canonical() + " |" + shape));
        }
        return byName.values();
    }

    private static Optional<String> describe(Value value) {
        if (value instanceof OperatorValue operator) {
            return describe(operator.underlying());
        }
        StringBuilder shape = new StringBuilder();
        switch (value) {
            case NativeValue built -> {
                appendArguments(shape, built.parameters());
                built.refinementsDeclaredApart().stream().sorted()
                        .forEach(refinement -> shape.append(" /").append(refinement));
            }
            case DefinedFunctionValue written -> appendArguments(shape, written.parameters());
            default -> {
                return Optional.empty();
            }
        }
        return Optional.of(shape.toString());
    }

    private static void appendArguments(StringBuilder shape, List<Parameter> parameters) {
        for (Parameter parameter : parameters) {
            if (!parameter.consumesArgument()) {
                shape.append(" /").append(parameter.name());
                continue;
            }
            shape.append(' ').append(parameter.name());
            appendAcceptedTypes(shape, parameter);
        }
    }

    private static void appendAcceptedTypes(StringBuilder shape, Parameter parameter) {
        Set<Datatype> accepted = parameter.acceptedTypes();
        if (accepted.isEmpty() || accepted.size() == Catalogue.DATATYPES.entries().size()) {
            return;
        }
        shape.append('<')
                .append(accepted.stream()
                        .map(Datatype::literalSpelling)
                        .sorted()
                        .collect(Collectors.joining(" ")))
                .append('>');
    }
}
