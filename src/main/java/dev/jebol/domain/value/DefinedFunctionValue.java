package dev.jebol.domain.value;

import dev.jebol.domain.eval.Binder;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public abstract sealed class DefinedFunctionValue implements DeclaresParameters
        permits FunctionValue, ClosureValue {

    private final AnyBlockValue spec;
    private final AnyBlockValue body;
    private final List<Parameter> parameters;
    private final List<String> localNames;
    private final Context closedOver;
    private final Context declaredWords;
    private final List<String> frameSpellings = new ArrayList<>();
    private final List<String> frameCanonicalNames = new ArrayList<>();
    private final int[] parameterFramePositions;

    DefinedFunctionValue(
            AnyBlockValue spec, AnyBlockValue body, List<Parameter> parameters,
            List<String> localNames, Context closedOver, Context declaredWords) {
        if (spec == null || body == null || closedOver == null) {
            throw new IllegalArgumentException("a function needs a spec, a body and a context");
        }
        this.spec = spec;
        this.body = body;
        this.parameters = List.copyOf(parameters);
        this.localNames = List.copyOf(localNames);
        this.closedOver = closedOver;
        this.declaredWords = declaredWords;
        this.parameterFramePositions = new int[this.parameters.size()];
        layOutFrame();
    }

    private void layOutFrame() {
        for (int index = 0; index < parameters.size(); index++) {
            Parameter parameter = parameters.get(index);
            boolean holdsSlot = parameter.consumesArgument() || parameter.kind() == ParameterKind.REFINEMENT;
            parameterFramePositions[index] = holdsSlot ? placeInFrame(parameter.name()) : NO_SLOT;
        }
        localNames.forEach(this::placeInFrame);
    }

    private int placeInFrame(String spelling) {
        String canonical = declaredWords.sharedCanonicalName(Context.canonicalise(spelling));
        int existing = frameCanonicalNames.indexOf(canonical);
        if (existing >= 0) {
            return existing;
        }
        frameSpellings.add(spelling);
        frameCanonicalNames.add(canonical);
        return frameCanonicalNames.size() - 1;
    }

    private static final int NO_SLOT = -1;

    public Set<String> declareFrameSlots() {
        Set<String> names = new LinkedHashSet<>(frameCanonicalNames);
        for (int index = 0; index < parameters.size(); index++) {
            if (!holdsFrameSlotForParameter(index)) {
                names.add(frameNameFor(parameters.get(index).name()));
            }
        }
        names.forEach(declaredWords::register);
        return names;
    }

    public String frameNameFor(String spelling) {
        String canonical = Context.canonicalise(spelling);
        int placed = frameCanonicalNames.indexOf(canonical);
        return placed < 0 ? canonical : frameCanonicalNames.get(placed);
    }

    protected Context makeFrameUnder(Context parent) {
        return Context.makeCallFrame(parent, frameSpellings, frameCanonicalNames);
    }

    public boolean holdsFrameSlotForParameter(int parameterIndex) {
        return parameterFramePositions[parameterIndex] != NO_SLOT;
    }

    public ContextSlot frameSlotForParameter(Context frame, int parameterIndex) {
        return frame.ownSlotAt(parameterFramePositions[parameterIndex]);
    }

    @Override
    public abstract Datatype datatype();

    abstract static class DefinedFunctionDatatype extends AnyFunctionDatatype {

        DefinedFunctionDatatype(String spelling) {
            super(spelling);
        }

        private static final int SPEC_AND_BODY = 2;

        abstract Value fromFunction(FunctionValue made);

        @Override
        public Value makeFrom(Value spec, Maker maker) {
            if (!(spec instanceof BlockValue parts)
                    || parts.remaining().size() < SPEC_AND_BODY
                    || !(parts.storage().at(1) instanceof BlockValue parameters)) {
                throw refuse(spec);
            }
            maker.checkParameters(parameters.atIndex(1));
            if (parts.remaining().size() != SPEC_AND_BODY
                    || !(parts.storage().at(2) instanceof BlockValue body)) {
                throw refuse(spec);
            }
            return fromFunction(maker.bindFunction(parameters.atIndex(1), body.atIndex(1)));
        }

        @Override
        public Value convert(Value value, Maker maker) {
            return makeFrom(value, maker);
        }

        @Override
        public Value construct(List<Value> contents, Construction construction) {
            if (!(Lists.first(contents) instanceof AnyBlockValue definition)
                    || definition.remaining().size() != 2
                    || !(definition.remaining().get(0) instanceof BlockValue functionSpec)
                    || !(definition.remaining().get(1) instanceof BlockValue body)) {
                throw refuseConstruction(contents);
            }
            Value made = construction.makeFunction(functionSpec, body);
            return made instanceof FunctionValue function ? fromFunction(function) : made;
        }
    }

    public abstract DefinedFunctionValue makeSameKindRunning(AnyBlockValue anotherBody, Context closedOverInstead);

    public abstract Context makeFreshCallFrame();

    @Override
    public DefinedFunctionValue copy(boolean deeply, Set<Datatype> kinds) {
        return Binder.cloneFunction(this);
    }

    public AnyBlockValue spec() {
        return spec;
    }

    public AnyBlockValue body() {
        return body;
    }

    public List<Parameter> parameters() {
        return parameters;
    }

    public List<String> localNames() {
        return localNames;
    }

    public Context closedOver() {
        return closedOver;
    }

    public Context declaredWords() {
        return declaredWords;
    }

    public int arity() {
        return (int) parameters.stream().filter(Parameter::consumesArgument).count();
    }

    @Override
    public Value reflect(AnyWordValue field) {
        return switch (field.canonical()) {
            case "spec" -> spec.copyAsCode().unbindInPlace(true);
            case "body" -> body.copyAsCode().unbindInPlace(true);
            case "words" -> spec.declaredParameters().unbindInPlace(false);
            case "types" -> listTypesets();
            case "title" -> spec.findTitle();
            default -> throw Raised.cannotUse(this, field.spelling());
        };
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DefinedFunctionValue function
                && function.datatype() == datatype()
                && function.spec.equals(spec)
                && function.body.equals(body)
                && function.parameters.equals(parameters)
                && function.localNames.equals(localNames)
                && function.closedOver.equals(closedOver)
                && function.declaredWords.equals(declaredWords);
    }

    @Override
    public int hashCode() {
        return Objects.hash(datatype(), spec, body, parameters, localNames, closedOver, declaredWords);
    }

    @Override
    public String toString() {
        return "function/" + arity();
    }
}
