package dev.jebol.domain.value;

public record NoneValue() implements Value {

    public static final Datatype TYPE = new Datatype("none") {

        @Override
        protected void refuseToBuildSomethingOutOfNothing(Value from) {
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return none();
        }
    };

    private static final NoneValue INSTANCE = new NoneValue();

    public static NoneValue none() {
        return INSTANCE;
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    public boolean atTail() {
        return true;
    }

    @Override
    public boolean isTruthy() {
        return false;
    }

    @Override
    public String toString() {
        return "none";
    }
}
