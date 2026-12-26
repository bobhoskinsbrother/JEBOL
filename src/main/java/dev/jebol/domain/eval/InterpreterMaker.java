package dev.jebol.domain.eval;

import dev.jebol.domain.host.ImagePort;
import dev.jebol.domain.render.EffectRefusal;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyFunctionValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.ClosureValue;
import dev.jebol.domain.value.CommandValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ContextSlot;
import dev.jebol.domain.value.DefinedFunctionValue;
import dev.jebol.domain.value.DispatcherHandle;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FunctionValue;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.HandleValue;
import dev.jebol.domain.value.ImageValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.PathTargetWithFields;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Maker;
import dev.jebol.domain.value.NativeValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.OperatorValue;
import dev.jebol.domain.value.SourceOrigin;
import dev.jebol.domain.value.StructSpec;
import dev.jebol.domain.value.StructValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class InterpreterMaker implements Maker {

    private final Evaluator evaluator;
    private final Context context;
    private final MakingWithoutEvaluating withoutEvaluating;

    public InterpreterMaker(Evaluator evaluator, Context context,
            MakingWithoutEvaluating withoutEvaluating) {
        this.evaluator = evaluator;
        this.context = context;
        this.withoutEvaluating = withoutEvaluating;
    }

    @Override
    public ObjectValue evaluateObject(AnyBlockValue body) {
        return evaluator.evaluateInto(evaluator.makeFreshObjectWithin(context), body);
    }

    @Override
    public Context fillFields(Context fields, AnyBlockValue body) {
        Binder.bindEachInPlace(body, fields, fields.listNamesItBinds());
        evaluator.evaluateOrRaise(body, context);
        return fields;
    }

    @Override
    public void checkParameters(AnyBlockValue spec) {
        FunctionSpec.readParametersIn(spec);
    }

    @Override
    public FunctionValue bindFunction(AnyBlockValue spec, AnyBlockValue body) {
        return Binder.bindFunctionsBody(spec, body, context);
    }

    @Override
    public Value applySystemFunction(String name, Value argument) {
        return evaluator.applyFunction(context.findSystemFunctionNamed(name), List.of(argument));
    }

    @Override
    public Value readSimpleValue(Value piece) {
        return evaluator.readSimpleValue(piece, context);
    }

    @Override
    public ErrorValue speakHere(ErrorValue error) {
        return evaluator.speakHere(error);
    }

    @Override
    public StructSpec.LayoutRegistry structLayouts() {
        return withoutEvaluating.structLayouts();
    }

    @Override
    public Optional<List<Value>> readValuesFrom(String source) {
        return withoutEvaluating.readValuesFrom(source);
    }

    @Override
    public Optional<Value> readDate(String written) {
        return withoutEvaluating.readDate(written);
    }

    @Override
    public AnyBlockValue readSource(String source, Optional<SourceOrigin> origin) {
        return withoutEvaluating.readSource(source, origin);
    }

    @Override
    public Optional<ImageValue> paintGob(GobValue gob) {
        EffectRefusal.refuseAnyUnder(gob, evaluator.systemContext().readValueAt("system", "dialects", "draw"));
        return evaluator.ports().screen().paintGob(gob).map(InterpreterMaker::imageFromPixels);
    }

    private static ImageValue imageFromPixels(ImagePort.Pixels painted) {
        ImageValue made = ImageValue.of(painted.wide(), painted.high());
        byte[] rgba = painted.rgba();
        for (int pixel = 0; pixel < painted.wide() * painted.high(); pixel++) {
            int at = pixel * 4;
            made.storage().setColourAt(pixel + 1, rgba[at] & 0xFF, rgba[at + 1] & 0xFF, rgba[at + 2] & 0xFF);
            made.storage().setAlphaAt(pixel + 1, rgba[at + 3] & 0xFF);
        }
        return made;
    }

    @Override
    public Value makeObjectFrom(ObjectValue prototype, BlockValue body) {
        return evaluator.evaluateInto(copyObject(prototype), body);
    }

    @Override
    public Value mergeObject(ObjectValue prototype, ObjectValue other) {
        return mergeObjects(prototype, other);
    }

    private ObjectValue copyObject(ObjectValue prototype) {
        ObjectValue built = evaluator.makeFreshObjectWithin(context);
        Context fields = built.context();
        prototype.context().listEverySlot().forEach(slot -> fields.registerCopy(slot,
                Binder.cloneAndRebind(slot.value(), Set.of(prototype.context()), fields)));
        return built;
    }

    private Value mergeObjects(ObjectValue prototype, ObjectValue other) {
        Context fields = Context.makeChildOf(context);
        prototype.context().listEverySlot()
                .forEach(slot -> fields.registerCopy(slot, slot.value()));
        other.context().listEverySlot()
                .forEach(slot -> fields.register(slot.spelling()).setBeneathAnyProtection(slot.value()));

        ObjectValue merged = new ObjectValue(fields);
        fields.pointItsOwnSelfAt(merged);
        Set<Context> sources = Set.of(prototype.context(), other.context());
        fields.listEverySlot().forEach(slot -> slot.setBeneathAnyProtection(
                Binder.cloneAndRebind(slot.value(), sources, fields)));
        return merged;
    }

    @Override
    public AnyFunctionValue makeFunctionFrom(AnyFunctionValue prototype, AnyBlockValue spec) {
        List<Value> parts = spec.remaining();
        if (parts.isEmpty()) {
            return prototype instanceof DefinedFunctionValue written
                    ? Binder.cloneFunction(written)
                    : prototype;
        }
        Value first = Lists.first(parts);
        Optional<AnyBlockValue> newSpecification = first instanceof AnyBlockValue given
                ? Optional.of(given)
                : Optional.empty();
        if (newSpecification.isEmpty() && !isWildcard(first)) {
            throw prototype.refuseAsPrototypeFor(spec);
        }
        newSpecification.ifPresent(FunctionSpec::readParametersIn);
        Optional<Value> newBody = parts.size() > 1 ? Optional.of(parts.get(1)) : Optional.empty();
        if (newBody.isPresent() && !takesBody(prototype, newBody.get())) {
            throw prototype.refuseAsPrototypeFor(spec);
        }
        return switch (prototype) {
            case DefinedFunctionValue written -> makeSameKindAs(written, Binder.bindFunctionsBody(
                    newSpecification.orElseGet(() -> asBlock(written.spec())),
                    newBody.map(this::asBlock).orElseGet(() -> written.body().copyAsCode()),
                    written.closedOver()));
            case NativeValue built -> newSpecification
                    .<AnyFunctionValue>map(given -> built.deriveWith(given, FunctionSpec.readParametersIn(given)))
                    .orElse(built);
            case OperatorValue operator -> newSpecification
                    .<AnyFunctionValue>map(given -> respecifyOperator(operator, given))
                    .orElse(operator);
        };
    }

    @Override
    public Value makeCommandFrom(AnyBlockValue definition) {
        List<Value> parts = definition.remaining();
        if (parts.size() != COMMAND_DEFINITION_PARTS
                || !(Lists.first(parts) instanceof AnyBlockValue spec)
                || !(parts.get(1) instanceof PathTargetWithFields extension)
                || !hasExtensionHandleFirst(extension)
                || !(parts.get(2) instanceof IntegerValue(long index))
                || index > LARGEST_COMMAND_INDEX) {
            throw Raised.of(EvaluationFailure.BAD_FUNC_DEF, definition);
        }
        CommandValue made = new CommandValue(spec, FunctionSpec.readParametersIn(spec), extension, index);
        if (made.findDispatcher().isEmpty()) {
            throw Raised.of(EvaluationFailure.BAD_EXTENSION, definition);
        }
        return made;
    }

    private static final int COMMAND_DEFINITION_PARTS = 3;

    private static final long LARGEST_COMMAND_INDEX = 0xFFFF;

    private boolean hasExtensionHandleFirst(PathTargetWithFields extension) {
        List<ContextSlot> fields = extension.context().slots();
        return !fields.isEmpty()
                && Lists.first(fields).value() instanceof HandleValue handle
                && handle.typeName().equals(DispatcherHandle.KIND_DISPATCHER_IS);
    }

    private boolean takesBody(AnyFunctionValue prototype, Value body) {
        return prototype instanceof DefinedFunctionValue && body instanceof AnyBlockValue;
    }

    private OperatorValue respecifyOperator(OperatorValue operator, AnyBlockValue specification) {
        return new OperatorValue(operator.operatorName(),
                makeFunctionFrom(operator.underlying(), BlockValue.of(List.of(specification))));
    }

    private DefinedFunctionValue makeSameKindAs(DefinedFunctionValue prototype, FunctionValue made) {
        return prototype instanceof ClosureValue ? made.asClosure() : made;
    }

    private AnyBlockValue asBlock(Value half) {
        return half instanceof AnyBlockValue block
                ? block
                : BlockValue.of(List.of());
    }

    private boolean isWildcard(Value first) {
        return first instanceof AnyWordValue star && star.canonical().equals("*");
    }

    @Override
    public Value makeStructFrom(StructValue prototype, Value spec) {
        StructValue made = prototype.separateCopy();
        if (spec instanceof BinaryValue octets) {
            made.startWith(octets);
            return made;
        }
        if (!(spec instanceof BlockValue written)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, spec);
        }
        made.startWith(BlockValue.of(evaluator.reduceLeavingSetWords(written)));
        return made;
    }
}
