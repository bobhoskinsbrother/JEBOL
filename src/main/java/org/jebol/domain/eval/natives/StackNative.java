package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.BootDeclarations;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.StackedCall;
import org.jebol.domain.eval.security.PolicyAccess;
import org.jebol.domain.eval.security.PolicyClass;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public class StackNative extends DefaultNative {

    static final int FRAME_VALUE_UNITS = 8;

    private final BootDeclarations declarations;

    public StackNative(BootDeclarations declarations) {
        this.declarations = declarations;
    }

    @Override
    public String nativeName() {
        return "stack";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("offset", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("block", "word", "func", "args", "size", "depth", "limit");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            evaluator.policies().require(PolicyClass.DEBUG, PolicyAccess.READ, Optional.empty());
            int offset = (int) ((IntegerValue) arguments.get(0)).magnitude();
            List<String> callsOpen = evaluator.nameEveryCallOpenInnermostFirst();
            if (offset < 0 || offset >= callsOpen.size()) {
                return NoneValue.none();
            }
            StackedCall call = evaluator.findStackedCall(offset).orElseThrow();
            if (refinements.contains("block")) {
                return call.block();
            }
            if (refinements.contains("word")) {
                return WordValue.of(callsOpen.get(offset));
            }
            if (refinements.contains("func")) {
                return call.function();
            }
            if (refinements.contains("args")) {
                return BlockValue.of(call.listArguments(declarations.listFunctionWords(call.function())));
            }
            if (refinements.contains("size")) {
                return IntegerValue.of((long) callsOpen.size() * FRAME_VALUE_UNITS);
            }
            if (refinements.contains("depth")) {
                return IntegerValue.of(callsOpen.size());
            }
            if (refinements.contains("limit")) {
                return IntegerValue.of(Evaluator.DEFAULT_MAXIMUM_DEPTH);
            }
            return BlockValue.of(callsOpen.subList(offset, callsOpen.size()).stream()
                    .<Value>map(WordValue::of).collect(Lists.snapshot()));
        };
    }
}
