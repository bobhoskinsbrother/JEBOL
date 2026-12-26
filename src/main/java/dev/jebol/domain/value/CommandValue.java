package dev.jebol.domain.value;

import dev.jebol.domain.eval.ExtensionDispatcher;
import dev.jebol.domain.eval.RefinedCallable;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class CommandValue extends DefaultNative {

    public static final Datatype TYPE = new AnyFunctionDatatype("command") {

        @Override
        public Value makeFrom(Value spec, Maker maker) {
            return spec instanceof AnyBlockValue definition && opensWithSpec(definition)
                    ? maker.makeCommandFrom(definition)
                    : super.makeFrom(spec, maker);
        }

        @Override
        public Value convert(Value value, Maker maker) {
            return value instanceof AnyBlockValue definition && opensWithSpec(definition)
                    ? maker.makeCommandFrom(definition)
                    : super.convert(value, maker);
        }

        private boolean opensWithSpec(AnyBlockValue definition) {
            List<Value> parts = definition.remaining();
            return parts.size() >= FEWEST_PARTS_FUNCTION_IS_MADE_FROM
                    && Lists.first(parts) instanceof AnyBlockValue;
        }
    };

    private static final int FEWEST_PARTS_FUNCTION_IS_MADE_FROM = 2;

    private static final int MOST_WORDS_COMMAND_CARRIES = 15;

    private final List<Parameter> declared;

    private final PathTargetWithFields extension;

    private final long index;

    public CommandValue(AnyBlockValue spec, List<Parameter> declared,
            PathTargetWithFields extension, long index) {
        this.declared = List.copyOf(declared);
        this.extension = extension;
        this.index = index;
        declare(spec, declared);
    }

    @Override
    public String nativeName() {
        return "command";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return declared;
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return declared.stream()
                .filter(parameter -> parameter.kind() == ParameterKind.REFINEMENT)
                .map(Parameter::name)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (declared.size() > MOST_WORDS_COMMAND_CARRIES) {
                throw Raised.of(EvaluationFailure.BAD_COMMAND);
            }
            return findDispatcher()
                    .orElseThrow(() -> Raised.of(EvaluationFailure.BAD_EXTENSION, (Value) extension))
                    .dispatch(index, arguments, refinements, evaluator, context);
        };
    }

    public Optional<ExtensionDispatcher> findDispatcher() {
        List<ContextSlot> fields = extension.context().slots();
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        return Lists.first(fields).value() instanceof HandleValue handle
                ? new DispatcherHandle(handle).findDispatcher()
                : Optional.empty();
    }
}
