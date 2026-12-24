package org.jebol.domain.eval.bincode;

import org.jebol.domain.value.BinaryStorage;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

public record BincodeContext(ObjectValue held) {

    private static final String BUFFER = "buffer";
    private static final String BUFFER_WRITE = "buffer-write";
    private static final String READ_MASK = "r-mask";
    private static final String WRITE_MASK = "w-mask";

    public static BincodeContext onto(BinaryValue buffer) {
        Context made = Context.root();
        made.register("type", WordValue.of("bincode"));
        made.register(BUFFER, buffer);
        made.register(BUFFER_WRITE, buffer);
        made.register(READ_MASK, IntegerValue.of(0));
        made.register(WRITE_MASK, IntegerValue.of(0));
        return new BincodeContext(new ObjectValue(made));
    }

    public static BincodeContext withBufferOfItsOwn() {
        return onto(new BinaryValue(BinaryStorage.writtenOnlyByItsMaker(), 1));
    }

    public BinaryStorage storage() {
        return readBuffer(BUFFER_WRITE).storage();
    }

    int readPosition() {
        return readBuffer(BUFFER).index() - 1;
    }

    int writePosition() {
        return readBuffer(BUFFER_WRITE).index() - 1;
    }

    void moveReaderTo(int position) {
        placeBuffer(BUFFER, position);
    }

    void moveWriterTo(int position) {
        placeBuffer(BUFFER_WRITE, position);
    }

    int bitMask() {
        return held.context().contains(READ_MASK)
                && held.context().findSlotFor(READ_MASK).value() instanceof IntegerValue(long mask)
                ? (int) mask
                : 0;
    }

    void keepBitMask(int mask) {
        held.context().register(READ_MASK, IntegerValue.of(mask));
    }

    public void requireWritable() {
        if (storage().isProtectedByScript()) {
            throw Raised.of(EvaluationFailure.PROTECTED);
        }
    }

    public void restart(byte[] octets) {
        requireWritable();
        BinaryStorage storage = storage();
        storage.emptyThoughProtected();
        storage.overwriteThoughProtected(1, octets);
        moveReaderTo(0);
        moveWriterTo(0);
    }

    private void placeBuffer(String field, int position) {
        held.context().register(field, new BinaryValue(storage(), position + 1));
    }

    private BinaryValue readBuffer(String field) {
        if (held.context().contains(field)) {
            Value buffer = held.context().findSlotFor(field).value();
            if (buffer instanceof BinaryValue octets) {
                return octets;
            }
        }
        throw Raised.of(EvaluationFailure.INVALID_ARG, held);
    }
}
