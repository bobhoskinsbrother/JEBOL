package org.jebol.domain.eval;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyFunctionValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.FunctionValue;
import org.jebol.domain.value.Maker;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SourceOrigin;
import org.jebol.domain.value.StructSpec;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.StructValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

@FunctionalInterface
public interface MakerSource {

    Maker makeMakerFor(Evaluator evaluator, Context where);

    static MakerSource none() {
        return (evaluator, where) -> RefusingMaker.INSTANCE;
    }

    final class RefusingMaker implements Maker {

        private static final RefusingMaker INSTANCE = new RefusingMaker();

        private RefusingMaker() {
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
            throw Raised.cannotUseAction(spec, "make");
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
            return layoutName -> Optional.empty();
        }

        @Override
        public Optional<List<Value>> readValuesFrom(String source) {
            return Optional.empty();
        }

        @Override
        public AnyBlockValue readSource(String source, Optional<SourceOrigin> origin) {
            throw Raised.cannotUseAction(StringValue.of(source), "to");
        }
    }
}
