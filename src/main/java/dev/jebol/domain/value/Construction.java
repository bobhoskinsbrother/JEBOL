package dev.jebol.domain.value;

import java.util.List;

public interface Construction {

    Value make(Datatype datatype, Value specification);

    Value makeFunction(AnyBlockValue spec, AnyBlockValue body);

    default AnyBlockValue readStructLayout(Value given) {
        return given instanceof AnyBlockValue layout ? layout : BlockValue.of(List.of());
    }

    static Construction refused() {
        return Refused.INSTANCE;
    }

    final class Refused implements Construction {

        private static final Refused INSTANCE = new Refused();

        private Refused() {
        }

        @Override
        public Value make(Datatype datatype, Value specification) {
            throw new IllegalStateException(
                    "nothing here makes a " + datatype.literalSpelling());
        }

        @Override
        public Value makeFunction(AnyBlockValue spec, AnyBlockValue body) {
            throw new IllegalStateException("nothing here makes a function");
        }
    }
}
