package dev.jebol.domain.eval;

import dev.jebol.domain.read.TranscodeResult;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyFunctionValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Construction;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FunctionValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Maker;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.SourceOrigin;
import dev.jebol.domain.value.StructSpec;
import dev.jebol.domain.value.StructValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

public final class MakingWithoutEvaluating implements Maker, Construction {

    private final MapValue registeredStructLayouts;

    public MakingWithoutEvaluating(MapValue registeredStructLayouts) {
        this.registeredStructLayouts = registeredStructLayouts;
    }

    @Override
    public Value make(Datatype datatype, Value specification) {
        return datatype.makeFrom(specification, this);
    }

    @Override
    public Value makeFunction(AnyBlockValue spec, AnyBlockValue body) {
        return bindFunction(spec, body);
    }

    @Override
    public Value makeObjectFrom(ObjectValue prototype, BlockValue body) {
        throw Raised.cannotUseAction(body, "make");
    }

    @Override
    public Value mergeObject(ObjectValue prototype, ObjectValue other) {
        throw Raised.cannotUseAction(other, "make");
    }

    @Override
    public Value makeFunctionFrom(AnyFunctionValue prototype, AnyBlockValue spec) {
        throw Raised.cannotUseAction(spec, "make");
    }

    @Override
    public Value makeCommandFrom(AnyBlockValue definition) {
        throw Raised.cannotUseAction(definition, "make");
    }

    @Override
    public Value makeStructFrom(StructValue prototype, Value spec) {
        throw Raised.cannotUseAction(spec, "make");
    }

    @Override
    public ObjectValue evaluateObject(AnyBlockValue body) {
        throw Raised.cannotUseAction(body, "make");
    }

    @Override
    public Context fillFields(Context fields, AnyBlockValue body) {
        throw Raised.cannotUseAction(body, "make");
    }

    @Override
    public void checkParameters(AnyBlockValue spec) {
        FunctionSpec.readParametersIn(spec);
    }

    @Override
    public FunctionValue bindFunction(AnyBlockValue spec, AnyBlockValue body) {
        return Binder.bindFunctionsBody(spec, body, Context.root());
    }

    @Override
    public Value applySystemFunction(String name, Value argument) {
        throw Raised.cannotUseAction(argument, "make");
    }

    @Override
    public Value readSimpleValue(Value piece) {
        return piece;
    }

    @Override
    public ErrorValue speakHere(ErrorValue error) {
        return error;
    }

    @Override
    public StructSpec.LayoutRegistry structLayouts() {
        return new RegisteredLayouts();
    }

    @Override
    public AnyBlockValue readStructLayout(Value given) {
        return switch (given) {
            case BlockValue layout -> layout;
            case WordValue name -> findStructLayout(name)
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, given));
            case IntegerValue identifier -> findStructLayout(identifier)
                    .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, given));
            default -> throw new IllegalArgumentException("a struct is laid out by a block, a word or a number");
        };
    }

    private Optional<AnyBlockValue> findStructLayout(Value key) {
        return registeredStructLayouts.select(key) instanceof AnyBlockValue layout
                ? Optional.of(layout)
                : Optional.empty();
    }

    private final class RegisteredLayouts implements StructSpec.LayoutRegistry {

        @Override
        public Optional<AnyBlockValue> apply(Value nameOrIdentifier) {
            return findStructLayout(nameOrIdentifier);
        }

        @Override
        public void remember(StructSpec layout) {
            IntegerValue identifier = IntegerValue.of(layout.identifier());
            if (findStructLayout(identifier).isEmpty()) {
                registeredStructLayouts.putWhetherProtectedOrNot(identifier, layout.declaration(), false);
            }
        }
    }

    @Override
    public Optional<List<Value>> readValuesFrom(String source) {
        return Transcoder.transcode(source).values().map(AnyBlockValue::remaining);
    }

    @Override
    public Optional<Value> readDate(String written) {
        return Transcoder.readDate(written);
    }

    @Override
    public AnyBlockValue readSource(String source, Optional<SourceOrigin> origin) {
        TranscodeResult read = Transcoder.transcode(source, this, origin);
        if (!read.succeeded()) {
            throw new Raised(read.error().orElseThrow());
        }
        return read.values().orElseThrow();
    }
}
